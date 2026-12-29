# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
# [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
# [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
# [S060] 2026-12-09 계약 형식은 schemas.py, 환경 설정은 config.py로 분리
# [S064] 2026-12-11 검색 모델 동시 처리·대기열도 설정값으로
# [S071] 2026-12-28 VOC 분류 제안 /internal/triage
# [S073] 2026-12-28 지식 초안 원안 /internal/knowledge-draft
# [S076] 2026-12-28 VOC 처리 도우미 한 단계 /internal/agent-step
import base64
import binascii
from collections import OrderedDict
from datetime import UTC, datetime
import json
import logging
import os
import re
import subprocess
import sys
import time
from threading import Lock, BoundedSemaphore
from uuid import UUID

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from . import signing
from .gateway_client import ModelBusy, ModelError, ModelTimeout
from .generation import DummyTextGenerator, TextGenerator
from .assistant import Assistant, RuleAssistant
from .config import assistant_from_env, category_suggester_from_env, drafter_from_env, generator_from_env, graph_extractor_from_env, retrieval_from_env, triager_from_env
from .graph import ONTOLOGY_VERSION, GraphExtractor, RuleGraphExtractor
from .morph import MAX_TEXT as MAX_MORPH_TEXT, MorphUnavailable, morph_from_env
from .parsing import MAX_INPUT
from .schemas import (EmbedRequest, EmbedResponse, ExtractGraphRequest, ExtractGraphResponse, GenerateRequest, GenerateResponse, InternalRequest, ParseRequest,
                      ParseResponse, RerankRequest, RerankResponse, TokenizeRequest, TokenizeResponse,
                      TriageRequest, TriageResponse, KnowledgeDraftRequest, KnowledgeDraftResponse,
                      AgentStepRequest, AgentStepResponse, DocumentCategoryRequest, DocumentCategoryResponse)
from .document_category import CategorySuggester, RuleCategorySuggester
from .triage import RuleTriager, Triager
from .knowledge_draft import Drafter, TemplateDrafter
from .retrieval import Embedder, Reranker

MAX_REQUEST = ((MAX_INPUT + 2) // 3) * 4 + 65_536
SKEW_SECONDS = 30
NONCE_PATTERN = re.compile(r"^[A-Za-z0-9-]{16,128}$")
log = logging.getLogger("ekl.ai")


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
               generation_concurrency: int = 1, generation_queue: int = 4,
               retrieval_concurrency: int = 2, retrieval_queue: int = 8, embedder: Embedder | None = None,
               reranker: Reranker | None = None, graph_extractor: GraphExtractor | None = None,
               morph=None, triager: Triager | None = None, drafter: Drafter | None = None,
               assistant: Assistant | None = None, categorizer: CategorySuggester | None = None) -> FastAPI:
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
    generator = generator if generator is not None else DummyTextGenerator()
    graph_extractor = graph_extractor if graph_extractor is not None else RuleGraphExtractor()
    triager = triager if triager is not None else RuleTriager()
    drafter = drafter if drafter is not None else TemplateDrafter()
    assistant = assistant if assistant is not None else RuleAssistant()
    categorizer = categorizer if categorizer is not None else RuleCategorySuggester()
    mode = getattr(generator, "mode", "DUMMY")
    nonces: dict[UUID, datetime] = {}
    nonce_lock = Lock()
    header_nonces: OrderedDict[str, float] = OrderedDict()
    parser_slots = BoundedSemaphore(2)
    generation_slots = GenerationSlots(generation_concurrency, generation_queue)
    retrieval_slots = GenerationSlots(retrieval_concurrency, retrieval_queue)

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

    # [S063] 2026-12-10 Kiwi 형태소 토큰: 키워드 색인과 질문을 같은 규칙으로
    @app.post("/internal/tokenize", response_model=TokenizeResponse)
    def tokenize(payload: TokenizeRequest):
        validate_envelope(payload)
        if morph is None:
            raise HTTPException(503, "MODEL_UNAVAILABLE")
        if any(len(text) > MAX_MORPH_TEXT for text in payload.texts):
            raise HTTPException(422, "INVALID_REQUEST")
        try:
            tokens = morph.tokenize(payload.texts)
        except MorphUnavailable:
            raise HTTPException(503, "MODEL_ERROR") from None
        log.info("tokenized request=%s analyzer=%s count=%d", payload.request_id, morph.analyzer, len(tokens))
        return {"analyzer": morph.analyzer, "tokens": tokens}

    # [S061] 2026-12-10 GraphRAG 추출. 생성 모델을 쓰므로 생성과 같은 대기열을 나눠 쓴다(질문이 밀리지 않게 대기는 짧게)
    @app.post("/internal/extract-graph", response_model=ExtractGraphResponse, response_model_by_alias=True)
    def extract_graph(payload: ExtractGraphRequest):
        remaining = validate_envelope(payload)
        started = time.monotonic()
        if not generation_slots.acquire(timeout=min(remaining - 1, 5)):
            raise HTTPException(503, "GENERATION_BUSY")
        try:
            graph = graph_extractor.extract(payload.text, max(remaining - (time.monotonic() - started) - 0.5, 1))
        except ModelTimeout:
            raise HTTPException(504, "TIMEOUT") from None
        except ModelBusy:
            raise HTTPException(503, "MODEL_BUSY") from None
        except ModelError:
            raise HTTPException(503, "MODEL_ERROR") from None
        finally:
            generation_slots.release()
        log.info("extracted graph request=%s mode=%s entities=%d relations=%d ms=%d", payload.request_id,
                 graph_extractor.mode, len(graph["entities"]), len(graph["relations"]),
                 (time.monotonic() - started) * 1000)
        return {"ontology_version": ONTOLOGY_VERSION, "mode": graph_extractor.mode, **graph}

    # [S071] 2026-12-28 VOC 분류 제안. 생성 모델을 쓰므로 생성 대기열을 나눠 쓴다(질문이 밀리지 않게 대기는 짧게)
    @app.post("/internal/triage", response_model=TriageResponse)
    def triage(payload: TriageRequest):
        remaining = validate_envelope(payload)
        departments = {item.key: item.name for item in payload.departments}
        references = {item.key: item.name for item in payload.references}
        duties = {item.key: item.description for item in payload.departments if item.description}
        if (len(departments) != len(payload.departments) or len(references) != len(payload.references)
                or any(not key.startswith("d") for key in departments)
                or any(not key.startswith("r") for key in references)):
            raise HTTPException(422, "INVALID_REQUEST")
        started = time.monotonic()
        if not generation_slots.acquire(timeout=min(remaining - 1, 5)):
            raise HTTPException(503, "GENERATION_BUSY")
        try:
            result = triager.triage(payload.prompt_version_id, payload.title, payload.text, departments, references,
                                    max(remaining - (time.monotonic() - started) - 0.5, 1), duties)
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
        log.info("triaged request=%s mode=%s prompt=%s flags=%s ms=%d", payload.request_id, triager.mode,
                 payload.prompt_version_id, ",".join(result["flags"]), (time.monotonic() - started) * 1000)
        return {"mode": triager.mode, "model": triager.model, "prompt_version_id": payload.prompt_version_id, **result}

    # [S082] 2026-12-30 문서 성격 제안. 검색하지 않고 Core가 보낸 제목과 본문만 본다
    @app.post("/internal/document-category", response_model=DocumentCategoryResponse)
    def document_category(payload: DocumentCategoryRequest):
        remaining = validate_envelope(payload)
        started = time.monotonic()
        if not generation_slots.acquire(timeout=min(remaining - 1, 5)):
            raise HTTPException(503, "GENERATION_BUSY")
        try:
            result = categorizer.suggest(payload.prompt_version_id, payload.title, payload.text,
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
        log.info("categorized request=%s mode=%s prompt=%s category=%s flags=%s ms=%d", payload.request_id,
                 categorizer.mode, payload.prompt_version_id, result["category"], ",".join(result["flags"]),
                 (time.monotonic() - started) * 1000)
        return {"mode": categorizer.mode, "model": categorizer.model, "prompt_version_id": payload.prompt_version_id,
                **result}

    # [S073] 2026-12-28 지식 초안 원안. 검색하지 않고 Core가 보낸 이슈 기록만 정리한다
    @app.post("/internal/knowledge-draft", response_model=KnowledgeDraftResponse)
    def knowledge_draft(payload: KnowledgeDraftRequest):
        remaining = validate_envelope(payload)
        material = payload.model_dump(include={"title", "voc_title", "voc", "decision", "reason", "outcome",
                                               "applicability", "limitations"})
        started = time.monotonic()
        if not generation_slots.acquire(timeout=min(remaining - 1, 5)):
            raise HTTPException(503, "GENERATION_BUSY")
        try:
            result = drafter.draft(payload.prompt_version_id, material,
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
        log.info("drafted request=%s mode=%s prompt=%s flags=%s ms=%d", payload.request_id, drafter.mode,
                 payload.prompt_version_id, ",".join(result["flags"]), (time.monotonic() - started) * 1000)
        return {"mode": drafter.mode, "model": drafter.model, "prompt_version_id": payload.prompt_version_id, **result}

    # [S076] 2026-12-28 VOC 처리 도우미 한 단계. 반복과 도구 실행은 Core가 하고, 여기서는 다음 할 일만 정한다
    @app.post("/internal/agent-step", response_model=AgentStepResponse)
    def agent_step(payload: AgentStepRequest):
        remaining = validate_envelope(payload)
        keys = [item.key for item in payload.departments]
        # open_issue shows an issue again under the key the list gave it, so a key may repeat across steps but must
        # always stand for the same kind and title.
        seen: dict[str, tuple[str, str]] = {}
        clash = False
        for done in payload.history:
            step_keys = [result.key for result in done.results]
            clash |= len(set(step_keys)) != len(step_keys)
            for result in done.results:
                clash |= seen.setdefault(result.key, (result.kind, result.title)) != (result.kind, result.title)
        if (len(set(keys)) != len(keys) or any(not key.startswith("d") for key in keys)
                or clash or len(set(payload.tools)) != len(payload.tools)
                or len(set(payload.kinds)) != len(payload.kinds) or ("TRIAGE" in payload.kinds and not keys)):
            raise HTTPException(422, "INVALID_REQUEST")
        request = payload.model_dump(include={"voc_title", "voc", "tools", "kinds", "departments", "history",
                                              "remaining_steps"})
        started = time.monotonic()
        if not generation_slots.acquire(timeout=min(remaining - 1, 5)):
            raise HTTPException(503, "GENERATION_BUSY")
        try:
            result = assistant.step(payload.prompt_version_id, request,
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
        log.info("agent step request=%s mode=%s prompt=%s action=%s tool=%s flags=%s ms=%d", payload.request_id,
                 assistant.mode, payload.prompt_version_id, result["action"], result["tool"],
                 ",".join(result["flags"]), (time.monotonic() - started) * 1000)
        return {"mode": assistant.mode, "model": assistant.model, "prompt_version_id": payload.prompt_version_id,
                **result}

    return app


def main() -> FastAPI:
    """uvicorn factory: `uvicorn app.main:main --factory`."""
    embedder, reranker = retrieval_from_env()
    return create_app(signing.parse_keys(os.environ.get("EKL_AI_SIGNING_KEY", "")), generator_from_env(),
                      generation_concurrency=int(os.environ.get("EKL_AI_GENERATION_CONCURRENCY", "1")),
                      generation_queue=int(os.environ.get("EKL_AI_GENERATION_QUEUE", "4")),
                      retrieval_concurrency=int(os.environ.get("EKL_AI_RETRIEVAL_CONCURRENCY", "2")),
                      retrieval_queue=int(os.environ.get("EKL_AI_RETRIEVAL_QUEUE", "8")),
                      embedder=embedder, reranker=reranker, graph_extractor=graph_extractor_from_env(),
                      morph=morph_from_env(), triager=triager_from_env(),
                      drafter=drafter_from_env(), assistant=assistant_from_env(),
                      categorizer=category_suggester_from_env())
