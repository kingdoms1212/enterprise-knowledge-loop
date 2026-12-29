# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S060] 2026-12-09 main.py에서 분리: 환경 변수로 모델·게이트웨이를 고르는 부분
"""Builds the generator, embedder and reranker from environment variables and the model registry."""
import json
import os
from pathlib import Path

from .gateway_client import GatewayClient
from .generation import DummyTextGenerator, ModelTextGenerator, TextGenerator
from .graph import GraphExtractor, ModelGraphExtractor, RuleGraphExtractor
from .retrieval import Embedder, ModelEmbedder, ModelReranker, Reranker
from .triage import ModelTriager, RuleTriager, Triager
from .knowledge_draft import Drafter, ModelDrafter, TemplateDrafter
from .document_category import CategorySuggester, ModelCategorySuggester, RuleCategorySuggester

REGISTRY = Path(__file__).resolve().parents[2] / "llm" / "models" / "registry.json"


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


# [S061] 2026-12-10 GraphRAG 추출기: MODEL 모드는 생성 모델로 JSON 추출, DUMMY 모드는 "원인: …" 같은 표시 줄만 읽음
def graph_extractor_from_env() -> GraphExtractor:
    if os.environ.get("EKL_AI_GENERATION_MODE", "DUMMY") != "MODEL":
        return RuleGraphExtractor()
    model = _pick(_registry(), "GENERATION", "EKL_LLM_GENERATION_MODEL")
    if model is None:
        raise ValueError("the registry has no generation model")
    return ModelGraphExtractor(_gateway(), model["name"], context_max=int(model.get("context_max") or 8192))



# [S071] 2026-12-28 VOC 분류 제안: MODEL 모드는 생성 모델로 JSON 제안, DUMMY 모드는 키워드 규칙
def triager_from_env() -> Triager:
    if os.environ.get("EKL_AI_GENERATION_MODE", "DUMMY") != "MODEL":
        return RuleTriager()
    model = _pick(_registry(), "GENERATION", "EKL_LLM_GENERATION_MODEL")
    if model is None:
        raise ValueError("the registry has no generation model")
    return ModelTriager(_gateway(), model["name"], context_max=int(model.get("context_max") or 8192))


# [S082] 2026-12-30 문서 성격 제안
def category_suggester_from_env() -> CategorySuggester:
    if os.environ.get("EKL_AI_GENERATION_MODE", "DUMMY") != "MODEL":
        return RuleCategorySuggester()
    model = _pick(_registry(), "GENERATION", "EKL_LLM_GENERATION_MODEL")
    if model is None:
        raise ValueError("the registry has no generation model")
    return ModelCategorySuggester(_gateway(), model["name"], context_max=int(model.get("context_max") or 8192))


# [S073] 2026-12-28 지식 초안 원안
def drafter_from_env() -> Drafter:
    if os.environ.get("EKL_AI_GENERATION_MODE", "DUMMY") != "MODEL":
        return TemplateDrafter()
    model = _pick(_registry(), "GENERATION", "EKL_LLM_GENERATION_MODEL")
    if model is None:
        raise ValueError("the registry has no generation model")
    return ModelDrafter(_gateway(), model["name"], context_max=int(model.get("context_max") or 8192))


# [S076] 2026-12-28 VOC 처리 도우미: 생성 모델을 같이 쓴다
def assistant_from_env():
    from .assistant import ModelAssistant, RuleAssistant
    if os.environ.get("EKL_AI_GENERATION_MODE", "DUMMY") != "MODEL":
        return RuleAssistant()
    model = _pick(_registry(), "GENERATION", "EKL_LLM_GENERATION_MODEL")
    if model is None:
        raise ValueError("the registry has no generation model")
    return ModelAssistant(_gateway(), model["name"], context_max=int(model.get("context_max") or 8192))
