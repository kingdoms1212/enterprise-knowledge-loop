# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
import pytest

from app.gateway_client import ModelBusy, ModelError, ModelTimeout
from app.main import create_app
from app.retrieval import ModelEmbedder, ModelReranker
from test_internal_api import KEY_ID, SECRET, SignedClient, envelope


class FakeGateway:
    def __init__(self, response=None, error=None):
        self.response, self.error, self.calls = response, error, []

    def post(self, path, payload, *, timeout=None):
        self.calls.append((path, payload))
        if self.error:
            raise self.error
        return self.response(payload) if callable(self.response) else self.response


def embeddings(payload):
    return {"embeddings": [[0.5, 0.25, 0.0] for _ in payload["input"]]}


def client_with(gateway, dimensions=3):
    return SignedClient(create_app({KEY_ID: SECRET}, embedder=ModelEmbedder(gateway, "bge-m3:latest", dimensions),
                                   reranker=ModelReranker(gateway, "bge-reranker-v2-m3")))


def embed_request(**changes):
    return {**envelope(), "model": "bge-m3:latest", "texts": ["휴가 규정", "출장비 정산"], **changes}


def rerank_request(**changes):
    return {**envelope(), "model": "bge-reranker-v2-m3", "query": "휴가는 며칠?",
            "documents": ["출장비", "연차 15일"], **changes}


def test_embed_returns_one_vector_per_text_through_the_gateway():
    gateway = FakeGateway(embeddings)
    response = client_with(gateway).post("/internal/embed", json=embed_request())
    assert response.status_code == 200
    assert response.json() == {"model": "bge-m3:latest", "dimensions": 3, "vectors": [[0.5, 0.25, 0.0]] * 2}
    assert gateway.calls == [("/api/embed", {"model": "bge-m3:latest", "input": ["휴가 규정", "출장비 정산"],
                                             "truncate": True, "keep_alive": "24h"})]


@pytest.mark.parametrize("response", [
    {"embeddings": [[0.1, 0.2, 0.3]]},                       # fewer vectors than texts
    {"embeddings": [[0.1, 0.2], [0.1, 0.2]]},                # wrong dimensions
    {"embeddings": [[0.1, 0.2, float("nan")]] * 2},          # not finite
    {"other": 1},
])
def test_a_malformed_embedding_is_a_model_error_not_a_result(response):
    assert client_with(FakeGateway(response)).post("/internal/embed", json=embed_request()).json() == {
        "detail": "MODEL_ERROR"}


def test_embed_rejects_another_model_and_blank_text():
    client = client_with(FakeGateway(embeddings))
    assert client.post("/internal/embed", json=embed_request(model="other")).json() == {"detail": "MODEL_MISMATCH"}
    assert client.post("/internal/embed", json=embed_request(texts=[" "])).status_code == 422
    assert client.post("/internal/embed", json=embed_request(texts=["x" * 4001])).status_code == 422


def test_without_models_embed_and_rerank_are_unavailable():
    client = SignedClient(create_app({KEY_ID: SECRET}))
    assert client.post("/internal/embed", json=embed_request()).json() == {"detail": "MODEL_UNAVAILABLE"}
    assert client.post("/internal/rerank", json=rerank_request()).json() == {"detail": "MODEL_UNAVAILABLE"}


def test_rerank_returns_scores_in_document_order():
    gateway = FakeGateway({"results": [{"index": 1, "relevance_score": 0.92}, {"index": 0, "relevance_score": -3.1}]})
    response = client_with(gateway).post("/internal/rerank", json=rerank_request())
    assert response.json() == {"model": "bge-reranker-v2-m3", "scores": [-3.1, 0.92]}
    assert gateway.calls[0] == ("/api/rerank", {"model": "bge-reranker-v2-m3", "query": "휴가는 며칠?",
                                                "documents": ["출장비", "연차 15일"], "top_n": 2})


@pytest.mark.parametrize("results", [
    [{"index": 0, "relevance_score": 0.1}],                                              # missing one
    [{"index": 0, "relevance_score": 0.1}, {"index": 0, "relevance_score": 0.2}],        # duplicate
    [{"index": 0, "relevance_score": 0.1}, {"index": 5, "relevance_score": 0.2}],        # out of range
    [{"index": 0, "relevance_score": 0.1}, {"index": 1, "relevance_score": "high"}],
])
def test_a_malformed_rerank_is_a_model_error(results):
    response = client_with(FakeGateway({"results": results})).post("/internal/rerank", json=rerank_request())
    assert response.json() == {"detail": "MODEL_ERROR"}


@pytest.mark.parametrize("error, status, code", [
    (ModelTimeout("t"), 504, "TIMEOUT"), (ModelBusy("b"), 503, "MODEL_BUSY"), (ModelError("e"), 503, "MODEL_ERROR"),
])
def test_gateway_failures_map_to_retryable_statuses(error, status, code):
    response = client_with(FakeGateway(error=error)).post("/internal/rerank", json=rerank_request())
    assert (response.status_code, response.json()["detail"]) == (status, code)
