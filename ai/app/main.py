# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
# [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
# [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
import base64
import binascii
from collections import OrderedDict
from datetime import UTC, datetime
import json
import logging
import os
from pathlib import Path
import re
import subprocess
import sys
import time
from threading import Lock, BoundedSemaphore
from typing import Literal
from uuid import UUID

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import AwareDatetime, BaseModel, Field

from . import signing
from .gateway_client import GatewayClient, ModelBusy, ModelError, ModelTimeout
from .generation import DummyTextGenerator, ModelTextGenerator, TextGenerator
from .parsing import MAX_INPUT
from .retrieval import Embedder, ModelEmbedder, ModelReranker, Reranker

MAX_REQUEST = ((MAX_INPUT + 2) // 3) * 4 + 65_536
SKEW_SECONDS = 30
NONCE_PATTERN = re.compile(r"^[A-Za-z0-9-]{16,128}$")
REGISTRY = Path(__file__).resolve().parents[2] / "llm" / "models" / "registry.json"
log = logging.getLogger("ekl.ai")


class InternalRequest(BaseModel):
    request_id: UUID
    schema_version: Literal["1"]
    deadline: AwareDatetime
    nonce: UUID


class ParseRequest(InternalRequest):
    task_id: UUID
    artifact_id: UUID
    config_version: Literal["document-parser-v1"]
    mime: Literal[
        "application/pdf", "text/plain",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    ]
    content_base64: str = Field(min_length=4, max_length=((MAX_INPUT + 2) // 3) * 4)


class Segment(BaseModel):
    page: int | None
    paragraph: int | None
    text: str


class ParseResponse(BaseModel):
    status: Literal["PARSED", "OCR_REQUIRED", "QUALITY_FAILED"]
    segments: list[Segment]


class GenerateRequest(InternalRequest):
    question: str = Field(min_length=1, max_length=1000)
    context: list[str] = Field(max_length=100)
    source_map: dict[str, str] = Field(max_length=100)
    token_budget: int = Field(ge=1, le=8192)
    prompt_version_id: str = Field(min_length=1, max_length=100)


class Usage(BaseModel):
    input_tokens: int
    output_tokens: int


class GenerateResponse(BaseModel):
    answer: str
    citation_keys: list[str]
    usage: Usage
    mode: Literal["DUMMY", "MODEL"]
    flags: list[Literal["NO_EVIDENCE", "OUTPUT_BLOCKED", "INJECTION_SUSPECTED"]]
    security_policy: str  # [S058] 2026-12-09 답변에 적용된 보안 전제 버전


class EmbedRequest(InternalRequest):
    model: str = Field(min_length=1, max_length=100)
    texts: list[str] = Field(min_length=1, max_length=64)


class EmbedResponse(BaseModel):
    model: str
    dimensions: int
    vectors: list[list[float]]


class RerankRequest(InternalRequest):
    model: str = Field(min_length=1, max_length=100)
    query: str = Field(min_length=1, max_length=1000)
    documents: list[str] = Field(min_length=1, max_length=40)


class RerankResponse(BaseModel):
    model: str
    scores: list[float]


MAX_RETRIEVAL_TEXT = 4000


class GenerationSlots:
    """Generation concurrency (initially 1) with a bounded queue. A full queue is rejected at once with 503."""

    def __init__(self, concurrency: int, queue: int):
        self.running = BoundedSemaphore(concurrency)
        self.capacity = concurrency + queue
        self.admitted = 0
        self.lock = Lock()

    def acquire(self, timeout: float) -> bool:
        with self.lock:
            if self.admitted >= self.capacity:
                return False
            self.admitted += 1
        if self.running.acquire(timeout=max(timeout, 0)):
            return True
        with self.lock:
            self.admitted -= 1
        return False

    def release(self):
        self.running.release()
        with self.lock:
            self.admitted -= 1


def create_app(signing_keys: dict[str, bytes], generator: TextGenerator | None = None, *,
               generation_concurrency: int = 1, generation_queue: int = 4, embedder: Embedder | None = None,
               reranker: Reranker | None = None) -> FastAPI:
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
    generator = generator if generator is not None else DummyTextGenerator()
    mode = getattr(generator, "mode", "DUMMY")
    nonces: dict[UUID, datetime] = {}
    nonce_lock = Lock()
    header_nonces: OrderedDict[str, float] = OrderedDict()
    parser_slots = BoundedSemaphore(2)
    generation_slots = GenerationSlots(generation_concurrency, generation_queue)
    retrieval_slots = GenerationSlots(2, 8)

    def reject(status: int, code: str) -> JSONResponse:
        return JSONResponse({"detail": code}, status)

    def check_signature(request: Request, body: bytes) -> JSONResponse | None:
        """Core -> AI HMAC (security strategy 4.3): METHOD, PATH, sha256(body), timestamp, nonce."""
        key_id = request.headers.get(signing.KEY_ID, "")
        timestamp = request.headers.get(signing.TIMESTAMP, "")
        nonce = request.headers.get(signing.NONCE, "")
        supplied = request.headers.get(signing.SIGNATURE, "")
        if not (key_id and timestamp and nonce and supplied) or key_id not in signing_keys:
            return reject(401, "UNAUTHORIZED")
        if not timestamp.isascii() or not timestamp.isdecimal() or abs(time.time() - int(timestamp)) > SKEW_SECONDS:
            return reject(401, "UNAUTHORIZED")
        if not NONCE_PATTERN.match(nonce):
            return reject(401, "UNAUTHORIZED")
        expected = signing.request_signature(signing_keys[key_id], request.method, request.url.path, body,
                                             timestamp, nonce)
        if not signing.matches(expected, supplied):
            return reject(401, "UNAUTHORIZED")
        now = time.monotonic()
        with nonce_lock:
            while header_nonces and next(iter(header_nonces.values())) <= now:
                header_nonces.popitem(last=False)
            if nonce in header_nonces:
                return reject(409, "REPLAYED_NONCE")
            if len(header_nonces) >= 100_000:
                return reject(503, "BUSY")
            header_nonces[nonce] = now + 2 * SKEW_SECONDS
        return None

    @app.middleware("http")
    async def limit_internal_requests(request: Request, call_next):
        if request.url.path.startswith("/internal/"):
            if not signing_keys:
                return reject(401, "UNAUTHORIZED")
            length = request.headers.get("content-length", "")
            if not length.isascii() or not length.isdecimal() or len(length) > 10:
                return reject(411, "CONTENT_LENGTH_REQUIRED")
            if int(length) > MAX_REQUEST or "transfer-encoding" in request.headers:
                return reject(413, "PAYLOAD_TOO_LARGE")
            failure = check_signature(request, await request.body())
            if failure is not None:
                return failure
        return await call_next(request)

    @app.exception_handler(RequestValidationError)
    async def invalid_request(request, error):
        return JSONResponse({"detail": "INVALID_REQUEST"}, 422)

    def validate_envelope(payload: InternalRequest):
        now = datetime.now(UTC)
        remaining = (payload.deadline - now).total_seconds()
        if remaining <= 0 or remaining > 60:
            raise HTTPException(408, "INVALID_DEADLINE")
        with nonce_lock:
            for nonce in [key for key, expiry in nonces.items() if expiry <= now]:
                del nonces[nonce]
            if payload.nonce in nonces:
                raise HTTPException(409, "REPLAYED_NONCE")
            if len(nonces) >= 10_000:
                raise HTTPException(503, "BUSY")
            nonces[payload.nonce] = payload.deadline
        return remaining

    @app.get("/health")
    def health():
        if not signing_keys:
            raise HTTPException(503, "SIGNING_KEY_REQUIRED")
        return {"status": "UP", "generation_mode": mode, "embedding_model": getattr(embedder, "model", None),
                "rerank_model": getattr(reranker, "model", None)}

    @app.post("/internal/parse", response_model=ParseResponse)
    def parse(payload: ParseRequest):
        remaining = validate_envelope(payload)
        try:
            content = base64.b64decode(payload.content_base64, validate=True)
        except (ValueError, binascii.Error):
            raise HTTPException(422, "INVALID_CONTENT") from None
        if not content or len(content) > MAX_INPUT:
            raise HTTPException(413, "PAYLOAD_TOO_LARGE")
        if not parser_slots.acquire(blocking=False):
            raise HTTPException(503, "PARSER_BUSY")
        try:
            result = subprocess.run(
                [sys.executable, "-m", "app.parsing", payload.mime],
                input=payload.content_base64.encode("ascii"), capture_output=True, check=True,
                timeout=min(remaining, 15),
            )
            return ParseResponse.model_validate_json(result.stdout)
        except subprocess.TimeoutExpired:
            raise HTTPException(504, "PARSE_TIMEOUT") from None
        except (OSError, ValueError, subprocess.CalledProcessError):
            raise HTTPException(503, "PARSER_ERROR") from None
        finally:
            parser_slots.release()

    @app.post("/internal/generate", response_model=GenerateResponse)
    def generate(payload: GenerateRequest):
        remaining = validate_envelope(payload)
        if len(payload.context) != len(payload.source_map):
            raise HTTPException(422, "INVALID_REQUEST")
        started = time.monotonic()
        if not generation_slots.acquire(timeout=min(remaining - 1, 30)):
            raise HTTPException(503, "GENERATION_BUSY")
        try:
            result = generator.generate(payload.question, payload.context, payload.source_map,
                                        payload.token_budget, payload.prompt_version_id,
                                        max(remaining - (time.monotonic() - started) - 0.5, 1))
        except ValueError as error:
            raise HTTPException(422, str(error) or "INVALID_REQUEST") from None
        except ModelTimeout:
            raise HTTPException(504, "TIMEOUT") from None
        except ModelBusy:
            raise HTTPException(503, "MODEL_BUSY") from None
        except ModelError:
            raise HTTPException(503, "MODEL_ERROR") from None
        finally:
            generation_slots.release()
        log.info("generated request=%s mode=%s prompt=%s security=%s input_tokens=%s output_tokens=%s flags=%s ms=%d",
                 payload.request_id, result["mode"], payload.prompt_version_id, result["security_policy"], result["usage"]["input_tokens"],
                 result["usage"]["output_tokens"], ",".join(result["flags"]),
                 (time.monotonic() - started) * 1000)
        return result

    def run_retrieval(remaining: float, call):
        """Shared by embed and rerank: bounded slots, model errors mapped like generation (never 'no evidence')."""
        started = time.monotonic()
        if not retrieval_slots.acquire(timeout=min(remaining - 1, 10)):
            raise HTTPException(503, "MODEL_BUSY")
        try:
            return call(max(remaining - (time.monotonic() - started) - 0.5, 1))
        except ModelTimeout:
            raise HTTPException(504, "TIMEOUT") from None
        except ModelBusy:
            raise HTTPException(503, "MODEL_BUSY") from None
        except ModelError:
            raise HTTPException(503, "MODEL_ERROR") from None
        finally:
            retrieval_slots.release()

    def check_model(configured, requested: str):
        if configured is None:
            raise HTTPException(503, "MODEL_UNAVAILABLE")
        # Core names the model its pipeline was indexed with; a different model would mix vector spaces.
        if configured.model != requested:
            raise HTTPException(422, "MODEL_MISMATCH")

    @app.post("/internal/embed", response_model=EmbedResponse)
    def embed(payload: EmbedRequest):
        remaining = validate_envelope(payload)
        check_model(embedder, payload.model)
        if any(not text.strip() or len(text) > MAX_RETRIEVAL_TEXT for text in payload.texts):
            raise HTTPException(422, "INVALID_REQUEST")
        vectors = run_retrieval(remaining, lambda timeout: embedder.embed(payload.texts, timeout))
        log.info("embedded request=%s model=%s count=%d", payload.request_id, embedder.model, len(vectors))
        return {"model": embedder.model, "dimensions": embedder.dimensions, "vectors": vectors}

    @app.post("/internal/rerank", response_model=RerankResponse)
    def rerank(payload: RerankRequest):
        remaining = validate_envelope(payload)
        check_model(reranker, payload.model)
        if any(not text.strip() or len(text) > MAX_RETRIEVAL_TEXT for text in payload.documents):
            raise HTTPException(422, "INVALID_REQUEST")
        scores = run_retrieval(remaining, lambda timeout: reranker.rerank(payload.query, payload.documents, timeout))
        log.info("reranked request=%s model=%s count=%d", payload.request_id, reranker.model, len(scores))
        return {"model": reranker.model, "scores": scores}

    return app


def _registry() -> dict:
    return json.loads(Path(os.environ.get("EKL_LLM_REGISTRY", REGISTRY)).read_text(encoding="utf-8"))


def _gateway() -> GatewayClient:
    return GatewayClient(os.environ.get("EKL_LLM_GATEWAY_URL", "https://127.0.0.1:11443"),
                         os.environ["EKL_LLM_GATEWAY_CA"], os.environ["EKL_LLM_GATEWAY_KEY"])


def _pick(registry: dict, role: str, variable: str) -> dict | None:
    models = {model["name"]: model for model in registry["models"] if model["role"] == role}
    name = os.environ.get(variable) or next(iter(models), None)
    if name is None:
        return None
    if name not in models:
        raise ValueError(f"{role.lower()} model {name} is not in the registry")
    return models[name]


def retrieval_from_env() -> tuple[Embedder | None, Reranker | None]:
    """Embedding and rerank run only in MODEL mode; in DUMMY mode Core keeps its development hash embedding."""
    if os.environ.get("EKL_AI_GENERATION_MODE", "DUMMY") != "MODEL":
        return None, None
    registry, client = _registry(), _gateway()
    embedding = _pick(registry, "EMBEDDING", "EKL_LLM_EMBEDDING_MODEL")
    rerank = _pick(registry, "RERANKER", "EKL_LLM_RERANK_MODEL")
    return (ModelEmbedder(client, embedding["name"], int(embedding["dimensions"])) if embedding else None,
            ModelReranker(client, rerank["name"]) if rerank else None)


def generator_from_env() -> TextGenerator:
    if os.environ.get("EKL_AI_GENERATION_MODE", "DUMMY") != "MODEL":
        return DummyTextGenerator()
    model = _pick(_registry(), "GENERATION", "EKL_LLM_GENERATION_MODEL")
    if model is None:
        raise ValueError("the registry has no generation model")
    return ModelTextGenerator(_gateway(), model["name"], context_max=int(model.get("context_max") or 8192))


def main() -> FastAPI:
    """uvicorn factory: `uvicorn app.main:main --factory`."""
    embedder, reranker = retrieval_from_env()
    return create_app(signing.parse_keys(os.environ.get("EKL_AI_SIGNING_KEY", "")), generator_from_env(),
                      generation_concurrency=int(os.environ.get("EKL_AI_GENERATION_CONCURRENCY", "1")),
                      generation_queue=int(os.environ.get("EKL_AI_GENERATION_QUEUE", "4")),
                      embedder=embedder, reranker=reranker)
