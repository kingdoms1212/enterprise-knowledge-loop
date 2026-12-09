# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
"""Embedding (bge-m3 on Ollama) and reranking (bge-reranker on llama.cpp), both through the verification gateway.

The AI service only turns text into numbers here. Which chunks may be searched, the SQL and every ACL check stay in
Core: Core sends only chunks that already passed the allowed-pair filter, and checks them again after this call.
Texts and scores are never logged.
"""
import math
from typing import Protocol

from .gateway_client import GatewayClient, ModelError


class Embedder(Protocol):
    model: str
    dimensions: int

    def embed(self, texts: list[str], timeout: float) -> list[list[float]]:
        ...


class Reranker(Protocol):
    model: str

    def rerank(self, query: str, documents: list[str], timeout: float) -> list[float]:
        ...


def _finite(values) -> bool:
    return isinstance(values, list) and all(
        isinstance(value, (int, float)) and not isinstance(value, bool) and math.isfinite(value) for value in values)


class ModelEmbedder:
    # Loading bge-m3 takes ~35 s, longer than Core's query deadline, so the model stays loaded for a day after use
    # instead of Ollama's 30-minute default. It is small (1.2 GB) next to the generation model.
    KEEP_ALIVE = "24h"

    def __init__(self, client: GatewayClient, model: str, dimensions: int):
        self.client, self.model, self.dimensions = client, model, dimensions

    def embed(self, texts: list[str], timeout: float) -> list[list[float]]:
        data = self.client.post("/api/embed", {"model": self.model, "input": texts, "truncate": True,
                                               "keep_alive": self.KEEP_ALIVE}, timeout=timeout)
        vectors = data.get("embeddings") if isinstance(data, dict) else None
        # A wrong count or length would silently pair a vector with the wrong chunk, so it is a model error.
        if not isinstance(vectors, list) or len(vectors) != len(texts) or any(
                not _finite(vector) or len(vector) != self.dimensions for vector in vectors):
            raise ModelError("invalid embedding response")
        return vectors


class ModelReranker:
    def __init__(self, client: GatewayClient, model: str):
        self.client, self.model = client, model

    def rerank(self, query: str, documents: list[str], timeout: float) -> list[float]:
        data = self.client.post("/api/rerank", {"model": self.model, "query": query, "documents": documents,
                                                "top_n": len(documents)}, timeout=timeout)
        results = data.get("results") if isinstance(data, dict) else None
        if not isinstance(results, list):
            raise ModelError("invalid rerank response")
        scores: list[float | None] = [None] * len(documents)
        for item in results:
            index = item.get("index") if isinstance(item, dict) else None
            score = item.get("relevance_score") if isinstance(item, dict) else None
            if (not isinstance(index, int) or isinstance(index, bool) or not 0 <= index < len(documents)
                    or scores[index] is not None or not _finite([score])):
                raise ModelError("invalid rerank response")
            scores[index] = float(score)
        if any(score is None for score in scores):
            raise ModelError("incomplete rerank response")
        return scores
