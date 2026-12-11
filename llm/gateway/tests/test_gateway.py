# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S039] 2026-12-02 로컬 LLM 격리 런타임과 검증 게이트웨이
# [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
# [S064] 2026-12-11 생성 서버 여러 대 주소와 용량 설정값
import asyncio
import base64
import json
import time
import uuid

import httpx
import pytest
from fastapi.testclient import TestClient

from gateway import signing
from gateway.app import Config, Limiter, Model, Rejected, create_app, parse_keys, parse_upstreams

SECRET = b"k" * 32
KEY = "test-1"


def config(**overrides) -> Config:
    base = dict(keys={KEY: SECRET}, models={
        "qwen3:8b": Model("qwen3:8b", "GENERATION", 8192), "bge-m3:latest": Model("bge-m3:latest", "EMBEDDING"),
        "bge-reranker-v2-m3": Model("bge-reranker-v2-m3", "RERANKER")}, rerank_upstream="http://reranker:8080")
    base.update(overrides)
    return Config(**base)


class Upstream:
    def __init__(self):
        self.calls: list[httpx.Request] = []

    def handler(self, request: httpx.Request) -> httpx.Response:
        self.calls.append(request)
        if request.url.path == "/api/version":
            return httpx.Response(200, json={"version": "test"})
        if request.url.path == "/api/embed":
            return httpx.Response(200, json={"embeddings": [[0.1, 0.2]]})
        if request.url.path == "/v1/rerank":
            return httpx.Response(200, json={"results": [{"index": 0, "relevance_score": 0.9}]})
        return httpx.Response(200, json={"message": {"role": "assistant", "content": "답 [S1]"}, "done": True})


@pytest.fixture
def upstream():
    return Upstream()


@pytest.fixture
def client(upstream):
    with TestClient(create_app(config(), httpx.MockTransport(upstream.handler))) as test_client:
        yield test_client


def chat_body(**overrides) -> dict:
    body = {"model": "qwen3:8b", "messages": [{"role": "user", "content": "질문"}], "stream": False}
    body.update(overrides)
    return body


def signed(client, path, payload=None, *, secret=SECRET, key=KEY, timestamp=None, nonce=None, tamper=None):
    body = b"" if payload is None else json.dumps(payload).encode()
    timestamp = str(int(time.time())) if timestamp is None else timestamp
    nonce = nonce or str(uuid.uuid4())
    model = "" if payload is None else payload.get("model", "")
    headers = signing.signed_headers(key, secret, "GET" if payload is None else "POST", path, body, timestamp, nonce, model)
    if tamper is not None:
        body = tamper(body)
    if payload is None:
        return client.get(path, headers=headers), nonce
    return client.post(path, content=body, headers={**headers, "content-type": "application/json"}), nonce


def test_signed_chat_is_forwarded_with_capped_generation_and_signed_response(client, upstream):
    response, nonce = signed(client, "/api/chat", chat_body())
    assert response.status_code == 200
    forwarded = json.loads(upstream.calls[0].content)
    assert forwarded["options"]["num_predict"] == 2048
    assert response.headers[signing.RESPONSE_SIGNATURE] == signing.response_signature(SECRET, nonce, 200, response.content)


def test_embed_and_version_are_forwarded(client):
    assert signed(client, "/api/embed", {"model": "bge-m3:latest", "input": ["문장"]})[0].status_code == 200
    assert signed(client, "/api/version")[0].status_code == 200


@pytest.mark.parametrize("change, code", [
    (dict(secret=b"x" * 32), "BAD_SIGNATURE"),
    (dict(key="other"), "UNKNOWN_KEY"),
    (dict(timestamp="1"), "STALE_REQUEST"),
    (dict(tamper=lambda body: body.replace(b'"user"', b'"system"')), "BAD_SIGNATURE"),
])
def test_bad_signatures_are_rejected_before_reaching_ollama(client, upstream, change, code):
    response, _ = signed(client, "/api/chat", chat_body(), **change)
    assert (response.status_code, response.json()["detail"]) == (401, code)
    assert not upstream.calls


def test_missing_signature_is_rejected(client):
    response = client.post("/api/chat", json=chat_body())
    assert (response.status_code, response.json()["detail"]) == (401, "SIGNATURE_REQUIRED")


def test_replayed_nonce_is_rejected(client):
    nonce = str(uuid.uuid4())
    assert signed(client, "/api/chat", chat_body(), nonce=nonce)[0].status_code == 200
    response, _ = signed(client, "/api/chat", chat_body(), nonce=nonce)
    assert (response.status_code, response.json()["detail"]) == (409, "REPLAYED_NONCE")


@pytest.mark.parametrize("path", ["/api/pull", "/api/delete", "/api/create", "/api/push", "/api/copy", "/api/tags",
                                  "/api/generate", "/"])
def test_management_and_unknown_paths_are_blocked(client, upstream, path):
    response = client.post(path, json={"model": "qwen3:8b"})
    assert (response.status_code, response.json()["detail"]) == (403, "PATH_NOT_ALLOWED")
    assert not upstream.calls


@pytest.mark.parametrize("payload, status, code", [
    (chat_body(model="llama3:70b"), 403, "MODEL_NOT_ALLOWED"),
    (chat_body(model="bge-m3:latest"), 403, "MODEL_NOT_ALLOWED"),
    (chat_body(stream=True), 400, "STREAM_NOT_ALLOWED"),
    (chat_body(tools=[{"type": "function"}]), 400, "FIELD_NOT_ALLOWED"),
    (chat_body(messages=[{"role": "user", "content": "x", "images": ["AAAA"]}]), 400, "INVALID_MESSAGES"),
    (chat_body(options={"num_ctx": 65536}), 400, "CONTEXT_TOO_LARGE"),
    (chat_body(options={"num_predict": 100000}), 400, "PREDICT_TOO_LARGE"),
    ({"model": "qwen3:8b", "input": ["x"]}, 403, "MODEL_NOT_ALLOWED"),
])
def test_request_content_is_restricted(client, upstream, payload, status, code):
    path = "/api/embed" if "input" in payload else "/api/chat"
    response, _ = signed(client, path, payload)
    assert (response.status_code, response.json()["detail"]) == (status, code)
    assert not upstream.calls


def test_large_or_chunked_bodies_are_rejected(upstream):
    with TestClient(create_app(config(max_body=100), httpx.MockTransport(upstream.handler))) as small:
        response, _ = signed(small, "/api/chat", chat_body(messages=[{"role": "user", "content": "x" * 200}]))
        assert response.status_code == 413


def test_upstream_failure_is_not_passed_through(upstream):
    def failing(request):
        return httpx.Response(500, json={"error": "internal detail"})
    with TestClient(create_app(config(), httpx.MockTransport(failing))) as broken:
        response, _ = signed(broken, "/api/chat", chat_body())
        assert (response.status_code, response.json()["detail"]) == (502, "UPSTREAM_ERROR")


def test_limiter_rejects_when_queue_is_full():
    async def scenario():
        limiter = Limiter(1, 0, 0.1)
        async with limiter.slot():
            with pytest.raises(Rejected) as error:
                async with limiter.slot():
                    pass
            return error.value.status
    assert asyncio.run(scenario()) == 503


def test_keys_must_be_long_and_well_formed():
    good = base64.b64encode(b"s" * 32).decode()
    assert parse_keys(f"gen-2026-12={good}, gen-2027-01={good}").keys() == {"gen-2026-12", "gen-2027-01"}
    with pytest.raises(ValueError):
        parse_keys("short=" + base64.b64encode(b"s" * 8).decode())
    with pytest.raises(ValueError):
        create_app(config(keys={}))


def rerank_body(**overrides) -> dict:
    body = {"model": "bge-reranker-v2-m3", "query": "질문", "documents": ["문서 하나", "문서 둘"], "top_n": 9}
    body.update(overrides)
    return body


def test_rerank_goes_to_the_rerank_server_with_top_n_capped(client, upstream):
    response, nonce = signed(client, "/api/rerank", rerank_body())
    assert response.status_code == 200
    call = upstream.calls[0]
    assert (call.url.host, call.url.path) == ("reranker", "/v1/rerank")
    assert json.loads(call.content)["top_n"] == 2
    assert response.headers[signing.RESPONSE_SIGNATURE] == signing.response_signature(SECRET, nonce, 200, response.content)


@pytest.mark.parametrize("change, status, code", [
    (dict(model="bge-m3:latest"), 403, "MODEL_NOT_ALLOWED"),
    (dict(documents=[]), 400, "INVALID_INPUT"),
    (dict(documents=["x"] * 65), 400, "INVALID_INPUT"),
    (dict(query=" "), 400, "INVALID_INPUT"),
    (dict(top_n=True), 400, "INVALID_INPUT"),
    (dict(return_text=True), 400, "FIELD_NOT_ALLOWED"),
])
def test_invalid_rerank_requests_never_reach_the_server(client, upstream, change, status, code):
    response, _ = signed(client, "/api/rerank", rerank_body(**change))
    assert (response.status_code, response.json()["detail"]) == (status, code)
    assert not upstream.calls


def test_rerank_without_a_configured_server_is_unavailable(upstream):
    with TestClient(create_app(config(rerank_upstream=""), httpx.MockTransport(upstream.handler))) as test_client:
        response, _ = signed(test_client, "/api/rerank", rerank_body())
    assert (response.status_code, response.json()["detail"]) == (503, "RERANK_UNAVAILABLE")
    assert not upstream.calls


def test_one_upstream_by_default_and_several_are_used_in_turn():
    assert parse_upstreams("http://ollama:11434/") == ["http://ollama:11434"]
    hosts = []

    def record(request):
        hosts.append(request.url.host)
        return httpx.Response(200, json={"message": {"role": "assistant", "content": "답"}, "done": True})
    app = create_app(config(upstream="http://gpu-a:11434, http://gpu-b:11434"), httpx.MockTransport(record))
    with TestClient(app) as test_client:
        for _ in range(3):
            assert signed(test_client, "/api/chat", chat_body())[0].status_code == 200
    assert hosts == ["gpu-a", "gpu-b", "gpu-a"]


@pytest.mark.parametrize("raw", ["", "ollama:11434", "http://a:1/api"])
def test_bad_upstream_addresses_are_refused_at_start(raw):
    with pytest.raises(ValueError):
        create_app(config(upstream=raw))


def test_capacity_comes_from_settings(monkeypatch, tmp_path):
    registry = tmp_path / "registry.json"
    registry.write_text(json.dumps({"models": []}), encoding="utf-8")
    monkeypatch.setenv("EKL_GW_KEYS", KEY + "=" + base64.b64encode(SECRET).decode())
    monkeypatch.setenv("EKL_GW_REGISTRY", str(registry))
    for name, value in {"CHAT_CONCURRENCY": "4", "CHAT_QUEUE": "32", "EMBED_CONCURRENCY": "6", "EMBED_QUEUE": "16",
                        "RERANK_CONCURRENCY": "3", "RERANK_QUEUE": "12", "QUEUE_WAIT_SECONDS": "5"}.items():
        monkeypatch.setenv("EKL_GW_" + name, value)
    loaded = Config.from_env()
    assert (loaded.chat_concurrency, loaded.chat_queue, loaded.embed_concurrency, loaded.embed_queue,
            loaded.rerank_concurrency, loaded.rerank_queue, loaded.queue_wait_seconds) == (4, 32, 6, 16, 3, 12, 5.0)
