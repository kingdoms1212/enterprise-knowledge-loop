# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S039] 2026-12-02 로컬 LLM 격리 런타임과 검증 게이트웨이
# [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
# [S064] 2026-12-11 동시 처리·대기열 전부 설정값으로, 생성 서버 여러 대 주소 받기(기본 1대)
"""Verification gateway in front of Ollama (LLM security strategy 5).

Ollama has no authentication, so it lives on an internal network with no published port and this gateway is the only
thing that can reach it. Every request must carry an HMAC signature over method, path, body hash, timestamp, nonce and
model. Only chat, embed, rerank and version are forwarded; model management APIs never are. Rerank goes to a separate
llama.cpp server on the same internal network, because Ollama has no rerank API.
"""
import asyncio
import base64
import binascii
import json
import logging
import os
import re
import time
from contextlib import AsyncExitStack, asynccontextmanager
from dataclasses import dataclass
from pathlib import Path
from threading import Lock

import httpx
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse, Response

from . import signing

log = logging.getLogger("ekl.gateway")

NONCE_PATTERN = re.compile(r"^[A-Za-z0-9-]{16,128}$")
CHAT_FIELDS = {"model", "messages", "stream", "options", "format", "keep_alive", "think"}
EMBED_FIELDS = {"model", "input", "truncate", "options", "keep_alive", "dimensions"}
RERANK_FIELDS = {"model", "query", "documents", "top_n"}
MESSAGE_FIELDS = {"role", "content"}
ROLES = {"system", "user", "assistant"}


class Rejected(Exception):
    def __init__(self, status: int, code: str):
        self.status, self.code = status, code


@dataclass(frozen=True)
class Model:
    name: str
    role: str
    context_max: int | None = None


@dataclass
class Config:
    keys: dict[str, bytes]
    models: dict[str, Model]
    upstream: str = "http://ollama:11434"
    rerank_upstream: str = ""
    max_body: int = 2_000_000
    skew_seconds: int = 30
    nonce_capacity: int = 100_000
    max_predict: int = 2048
    max_embed_inputs: int = 128
    max_rerank_documents: int = 64
    max_rerank_chars: int = 8000
    chat_concurrency: int = 1
    chat_queue: int = 4
    embed_concurrency: int = 2
    embed_queue: int = 8
    rerank_concurrency: int = 1
    rerank_queue: int = 8
    queue_wait_seconds: float = 30.0
    chat_timeout_seconds: float = 180.0
    embed_timeout_seconds: float = 60.0
    rerank_timeout_seconds: float = 30.0

    @staticmethod
    def from_env() -> "Config":
        """Every capacity number is a setting: one GPU today, a server with more GPUs or hosts needs only new values."""
        env = os.environ.get
        return Config(keys=parse_keys(env("EKL_GW_KEYS", "")),
                      models=load_registry(Path(env("EKL_GW_REGISTRY", "/etc/ekl/registry.json"))),
                      upstream=env("EKL_GW_UPSTREAM", "http://ollama:11434"),
                      rerank_upstream=env("EKL_GW_RERANK_UPSTREAM", ""),
                      chat_concurrency=int(env("EKL_GW_CHAT_CONCURRENCY", "1")),
                      chat_queue=int(env("EKL_GW_CHAT_QUEUE", "4")),
                      embed_concurrency=int(env("EKL_GW_EMBED_CONCURRENCY", "2")),
                      embed_queue=int(env("EKL_GW_EMBED_QUEUE", "8")),
                      rerank_concurrency=int(env("EKL_GW_RERANK_CONCURRENCY", "1")),
                      rerank_queue=int(env("EKL_GW_RERANK_QUEUE", "8")),
                      queue_wait_seconds=float(env("EKL_GW_QUEUE_WAIT_SECONDS", "30")),
                      max_predict=int(env("EKL_GW_MAX_PREDICT", "2048")))


def parse_upstreams(raw: str) -> list[str]:
    """`http://a:11434[,http://b:11434]`. One address (the default) behaves exactly as before."""
    addresses = [part.strip().rstrip("/") for part in raw.split(",") if part.strip()]
    if not addresses or any(not re.fullmatch(r"https?://[^/\s]+", item) for item in addresses):
        raise ValueError("EKL_GW_UPSTREAM must be http(s)://host:port[,http(s)://host:port]")
    return addresses


class UpstreamPool:
    """Ollama servers for chat, embed and version. Picks them in turn; with one server it is always that one.

    Only the seam for a bigger deployment: no health checks or weights. With N servers, raise EKL_GW_CHAT_CONCURRENCY
    to the total number of generations they can run at once.
    """

    def __init__(self, clients: list[httpx.AsyncClient]):
        self.clients, self.turn = clients, 0

    def pick(self) -> httpx.AsyncClient:
        client = self.clients[self.turn % len(self.clients)]
        self.turn += 1
        return client


def parse_keys(raw: str) -> dict[str, bytes]:
    """`key_id=base64secret[,key_id=base64secret]`. Two entries let a key rotate without downtime."""
    keys = {}
    for entry in filter(None, (part.strip() for part in raw.split(","))):
        key_id, _, encoded = entry.partition("=")
        try:
            secret = base64.b64decode(encoded, validate=True)
        except binascii.Error as error:
            raise ValueError(f"key {key_id!r} is not base64") from error
        if not re.fullmatch(r"[A-Za-z0-9._-]{1,64}", key_id) or len(secret) < 32:
            raise ValueError(f"key {key_id!r} needs a simple id and at least 32 random bytes")
        keys[key_id] = secret
    return keys


def load_registry(path: Path) -> dict[str, Model]:
    data = json.loads(path.read_text(encoding="utf-8"))
    return {item["name"]: Model(item["name"], item["role"], item.get("context_max")) for item in data["models"]}


class NonceStore:
    def __init__(self, capacity: int):
        self.capacity, self.expiry, self.lock = capacity, {}, Lock()

    def remember(self, nonce: str, until: float) -> None:
        now = time.time()
        with self.lock:
            for key in [key for key, expiry in self.expiry.items() if expiry <= now]:
                del self.expiry[key]
            if nonce in self.expiry:
                raise Rejected(409, "REPLAYED_NONCE")
            if len(self.expiry) >= self.capacity:
                raise Rejected(503, "BUSY")
            self.expiry[nonce] = until


class Limiter:
    """Bounded concurrency with a short queue: when the queue is full the caller gets 503 instead of waiting."""

    def __init__(self, concurrency: int, queue: int, wait_seconds: float):
        self.slots, self.queue, self.wait, self.waiting = asyncio.Semaphore(concurrency), queue, wait_seconds, 0

    @asynccontextmanager
    async def slot(self):
        if self.slots.locked() and self.waiting >= self.queue:
            raise Rejected(503, "BUSY")
        self.waiting += 1
        try:
            await asyncio.wait_for(self.slots.acquire(), self.wait)
        except TimeoutError as error:
            raise Rejected(503, "BUSY") from error
        finally:
            self.waiting -= 1
        try:
            yield
        finally:
            self.slots.release()


def create_app(config: Config, transport: httpx.AsyncBaseTransport | None = None) -> FastAPI:
    if not config.keys:
        raise ValueError("EKL_GW_KEYS is required")
    upstreams = parse_upstreams(config.upstream)
    nonces = NonceStore(config.nonce_capacity)
    limiters = {"/api/chat": Limiter(config.chat_concurrency, config.chat_queue, config.queue_wait_seconds),
                "/api/embed": Limiter(config.embed_concurrency, config.embed_queue, config.queue_wait_seconds),
                "/api/rerank": Limiter(config.rerank_concurrency, config.rerank_queue, config.queue_wait_seconds)}
    timeouts = {"/api/chat": config.chat_timeout_seconds, "/api/embed": config.embed_timeout_seconds,
                "/api/rerank": config.rerank_timeout_seconds, "/api/version": 10.0}
    # Where each allowed path goes. Rerank is served by llama.cpp's /v1/rerank on its own internal host.
    targets = {"/api/chat": "/api/chat", "/api/embed": "/api/embed", "/api/version": "/api/version",
               "/api/rerank": config.rerank_upstream.rstrip("/") + "/v1/rerank" if config.rerank_upstream else ""}

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        async with AsyncExitStack() as stack:
            app.state.pool = UpstreamPool([await stack.enter_async_context(
                httpx.AsyncClient(base_url=address, transport=transport, follow_redirects=False))
                for address in upstreams])
            yield

    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None, lifespan=lifespan)

    @app.exception_handler(Rejected)
    async def rejected(request: Request, error: Rejected):
        log.info("rejected path=%s status=%s code=%s", request.url.path, error.status, error.code)
        return JSONResponse({"detail": error.code}, error.status)

    async def read_body(request: Request) -> bytes:
        if "transfer-encoding" in request.headers:
            raise Rejected(411, "CONTENT_LENGTH_REQUIRED")
        length = request.headers.get("content-length", "")
        if not length.isascii() or not length.isdecimal() or len(length) > 10:
            raise Rejected(411, "CONTENT_LENGTH_REQUIRED")
        if int(length) > config.max_body:
            raise Rejected(413, "PAYLOAD_TOO_LARGE")
        body = await request.body()
        if len(body) != int(length):
            raise Rejected(400, "INVALID_REQUEST")
        return body

    def verify(request: Request, body: bytes, model: str) -> tuple[str, str]:
        headers = request.headers
        key_id, timestamp = headers.get(signing.KEY_ID, ""), headers.get(signing.TIMESTAMP, "")
        nonce, supplied = headers.get(signing.NONCE, ""), headers.get(signing.SIGNATURE, "")
        if not (key_id and timestamp and nonce and supplied):
            raise Rejected(401, "SIGNATURE_REQUIRED")
        secret = config.keys.get(key_id)
        if secret is None:
            raise Rejected(401, "UNKNOWN_KEY")
        if not timestamp.isdecimal() or abs(time.time() - int(timestamp)) > config.skew_seconds:
            raise Rejected(401, "STALE_REQUEST")
        if not NONCE_PATTERN.fullmatch(nonce):
            raise Rejected(401, "INVALID_NONCE")
        expected = signing.request_signature(secret, request.method, request.url.path, body, timestamp, nonce, model)
        if not signing.matches(expected, supplied):
            raise Rejected(401, "BAD_SIGNATURE")
        nonces.remember(nonce, int(timestamp) + 2 * config.skew_seconds)
        return key_id, nonce

    def parse(body: bytes) -> dict:
        try:
            payload = json.loads(body)
        except (UnicodeDecodeError, json.JSONDecodeError) as error:
            raise Rejected(400, "INVALID_JSON") from error
        if not isinstance(payload, dict) or not isinstance(payload.get("model"), str):
            raise Rejected(400, "INVALID_REQUEST")
        return payload

    def check_model(name: str, role: str) -> Model:
        model = config.models.get(name)
        if model is None or model.role != role:
            raise Rejected(403, "MODEL_NOT_ALLOWED")
        return model

    def check_chat(payload: dict) -> dict:
        if set(payload) - CHAT_FIELDS:
            raise Rejected(400, "FIELD_NOT_ALLOWED")
        if payload.get("stream") is not False:
            raise Rejected(400, "STREAM_NOT_ALLOWED")
        messages = payload.get("messages")
        if not isinstance(messages, list) or not messages or any(
                not isinstance(item, dict) or set(item) - MESSAGE_FIELDS or item.get("role") not in ROLES
                or not isinstance(item.get("content"), str) for item in messages):
            raise Rejected(400, "INVALID_MESSAGES")
        model = check_model(payload["model"], "GENERATION")
        options = dict(payload.get("options") or {})
        context = options.get("num_ctx")
        if context is not None and (not isinstance(context, int) or context > (model.context_max or 8192)):
            raise Rejected(400, "CONTEXT_TOO_LARGE")
        predict = options.get("num_predict", config.max_predict)
        if not isinstance(predict, int) or predict < 1 or predict > config.max_predict:
            raise Rejected(400, "PREDICT_TOO_LARGE")
        options["num_predict"] = predict
        return {**payload, "options": options}

    def check_embed(payload: dict) -> dict:
        if set(payload) - EMBED_FIELDS:
            raise Rejected(400, "FIELD_NOT_ALLOWED")
        check_model(payload["model"], "EMBEDDING")
        inputs = payload.get("input")
        items = [inputs] if isinstance(inputs, str) else inputs
        if not isinstance(items, list) or not items or len(items) > config.max_embed_inputs or any(
                not isinstance(item, str) for item in items):
            raise Rejected(400, "INVALID_INPUT")
        return payload

    def check_rerank(payload: dict) -> dict:
        if not config.rerank_upstream:
            raise Rejected(503, "RERANK_UNAVAILABLE")
        if set(payload) - RERANK_FIELDS:
            raise Rejected(400, "FIELD_NOT_ALLOWED")
        check_model(payload["model"], "RERANKER")
        query, documents = payload.get("query"), payload.get("documents")
        if not isinstance(query, str) or not query.strip() or len(query) > config.max_rerank_chars:
            raise Rejected(400, "INVALID_INPUT")
        if not isinstance(documents, list) or not documents or len(documents) > config.max_rerank_documents or any(
                not isinstance(item, str) or len(item) > config.max_rerank_chars for item in documents):
            raise Rejected(400, "INVALID_INPUT")
        top_n = payload.get("top_n", len(documents))
        if not isinstance(top_n, int) or isinstance(top_n, bool) or top_n < 1:
            raise Rejected(400, "INVALID_INPUT")
        return {**payload, "top_n": min(top_n, len(documents))}

    async def forward(request: Request, path: str, key_id: str, nonce: str, payload: dict | None) -> Response:
        started = time.monotonic()
        client: httpx.AsyncClient = request.app.state.pool.pick()
        try:
            if payload is None:
                upstream = await client.get(targets[path], timeout=timeouts[path])
            else:
                upstream = await client.post(targets[path], json=payload, timeout=timeouts[path])
        except httpx.TimeoutException as error:
            raise Rejected(504, "UPSTREAM_TIMEOUT") from error
        except httpx.HTTPError as error:
            raise Rejected(502, "UPSTREAM_ERROR") from error
        status = upstream.status_code if upstream.status_code < 500 else 502
        content = upstream.content if upstream.status_code < 500 else b'{"detail":"UPSTREAM_ERROR"}'
        log.info("forwarded path=%s model=%s key=%s status=%s ms=%d", path, (payload or {}).get("model", ""),
                 key_id, status, (time.monotonic() - started) * 1000)
        return Response(content, status, media_type="application/json", headers={
            signing.RESPONSE_SIGNATURE: signing.response_signature(config.keys[key_id], nonce, status, content)})

    @app.get("/healthz")
    def healthz():
        return {"status": "UP"}

    @app.get("/api/version")
    async def version(request: Request):
        key_id, nonce = verify(request, b"", "")
        return await forward(request, "/api/version", key_id, nonce, None)

    @app.post("/api/chat")
    async def chat(request: Request):
        body = await read_body(request)
        payload = parse(body)
        key_id, nonce = verify(request, body, payload["model"])
        checked = check_chat(payload)
        async with limiters["/api/chat"].slot():
            return await forward(request, "/api/chat", key_id, nonce, checked)

    @app.post("/api/embed")
    async def embed(request: Request):
        body = await read_body(request)
        payload = parse(body)
        key_id, nonce = verify(request, body, payload["model"])
        checked = check_embed(payload)
        async with limiters["/api/embed"].slot():
            return await forward(request, "/api/embed", key_id, nonce, checked)

    @app.post("/api/rerank")
    async def rerank(request: Request):
        body = await read_body(request)
        payload = parse(body)
        key_id, nonce = verify(request, body, payload["model"])
        checked = check_rerank(payload)
        async with limiters["/api/rerank"].slot():
            return await forward(request, "/api/rerank", key_id, nonce, checked)

    @app.api_route("/{path:path}", methods=["GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"])
    def blocked(path: str):
        raise Rejected(403, "PATH_NOT_ALLOWED")

    return app


def main() -> FastAPI:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    return create_app(Config.from_env())
