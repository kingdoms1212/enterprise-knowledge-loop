# 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
# [S060] 2026-12-09 main.py에서 분리: Core–AI 계약의 요청·응답 형식 (contracts/core-ai.openapi.json과 같음)
"""Request and response bodies of the internal API. The contract test compares them with the OpenAPI file."""
from typing import Literal
from uuid import UUID

from pydantic import AwareDatetime, BaseModel, Field

from .parsing import MAX_INPUT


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


# [S063] 2026-12-10 Kiwi 형태소 키워드 토큰
class TokenizeRequest(InternalRequest):
    texts: list[str] = Field(min_length=1, max_length=64)


class TokenizeResponse(BaseModel):
    analyzer: str
    tokens: list[str]


# [S061] 2026-12-10 GraphRAG 엔티티·관계 추출
class ExtractGraphRequest(InternalRequest):
    ontology_version: Literal["issue-graph-v1"]
    text: str = Field(min_length=1, max_length=12_000)


class GraphEntity(BaseModel):
    type: Literal["PRODUCT", "SYMPTOM", "CAUSE", "ACTION"]
    name: str


class GraphRelation(BaseModel):
    from_: int = Field(alias="from", serialization_alias="from")
    to: int
    type: Literal["CAUSED_BY", "RESOLVED_BY", "AFFECTS"]


class ExtractGraphResponse(BaseModel):
    ontology_version: str
    mode: Literal["DUMMY", "MODEL"]
    entities: list[GraphEntity]
    relations: list[GraphRelation]



# [S071] 2026-12-28 VOC 분류 제안. 부서·참고 자료 후보는 Core가 권한으로 고른 것만 key로 보낸다
class TriageCandidate(BaseModel):
    key: str = Field(pattern=r"^[dr]\d{1,3}$")
    name: str = Field(min_length=1, max_length=200)
    # [S072] 부서가 하는 일(부서 후보만). 없으면 이름만 프롬프트에 넣는다
    description: str | None = Field(default=None, min_length=1, max_length=300)


class TriageRequest(InternalRequest):
    prompt_version_id: str = Field(min_length=1, max_length=100)
    title: str = Field(max_length=300)
    text: str = Field(min_length=1, max_length=8000)
    departments: list[TriageCandidate] = Field(min_length=1, max_length=80)
    references: list[TriageCandidate] = Field(max_length=10)


class TriageResponse(BaseModel):
    mode: Literal["DUMMY", "MODEL"]
    model: str | None
    prompt_version_id: str
    type: Literal["COMPLAINT", "PROPOSAL", "REQUEST", "INQUIRY"]
    urgency: Literal["NORMAL", "HIGH", "URGENT"]
    primary_department: str | None
    related_departments: list[str]
    references: list[str]
    reason: str | None
    flags: list[Literal["INJECTION_SUSPECTED", "OUTPUT_BLOCKED", "DROPPED_UNKNOWN_KEYS"]]


# [S082] 2026-12-30 문서 성격 제안
class DocumentCategoryRequest(InternalRequest):
    prompt_version_id: str = Field(min_length=1, max_length=100)
    title: str = Field(max_length=255)
    text: str = Field(max_length=6000)


class DocumentCategoryResponse(BaseModel):
    mode: Literal["DUMMY", "MODEL"]
    model: str | None
    prompt_version_id: str
    category: Literal["POLICY", "PROCEDURE", "INCIDENT", "TECHNICAL", "NOTICE", "OTHER"]
    reason: str | None
    flags: list[Literal["INJECTION_SUSPECTED", "OUTPUT_BLOCKED"]]


# [S073] 2026-12-28 지식 초안 원안(종결된 이슈의 기록만 자료로)
class KnowledgeDraftRequest(InternalRequest):
    prompt_version_id: str = Field(min_length=1, max_length=100)
    title: str = Field(max_length=255)
    voc_title: str = Field(max_length=300)
    voc: str = Field(max_length=8000)
    decision: str = Field(max_length=4000)
    reason: str = Field(max_length=4000)
    outcome: str = Field(min_length=1, max_length=8000)
    applicability: str = Field(max_length=2000)
    limitations: str = Field(max_length=2000)


class KnowledgeDraftSections(BaseModel):
    problem: str
    solution: str
    conditions: str
    limitations: str


class KnowledgeDraftResponse(BaseModel):
    mode: Literal["DUMMY", "MODEL"]
    model: str | None
    prompt_version_id: str
    title: str
    sections: KnowledgeDraftSections
    body: str
    flags: list[Literal["INJECTION_SUSPECTED", "OUTPUT_BLOCKED"]]


# [S076] 2026-12-28 VOC 처리 도우미 한 단계
# [S083] 2026-12-30 도우미 도구에 follow_relation 추가
class AgentResult(BaseModel):
    key: str = Field(pattern=r"^[si]\d{1,2}$")
    kind: Literal["DOCUMENT", "KNOWLEDGE_VERSION", "ISSUE"]
    title: str = Field(max_length=300)
    text: str = Field(default="", max_length=2000)


class AgentDone(BaseModel):
    step: int = Field(ge=1, le=6)
    tool: Literal["search", "similar_issues", "open_issue", "follow_relation"]
    argument: str | None = Field(default=None, max_length=200)
    outcome: Literal["OK", "EMPTY", "NOT_FOUND", "INVALID_ARGUMENT"] = "OK"
    results: list[AgentResult] = Field(default_factory=list, max_length=10)


class AgentStepRequest(InternalRequest):
    prompt_version_id: str = Field(min_length=1, max_length=100)
    voc_title: str = Field(max_length=300)
    voc: str = Field(min_length=1, max_length=8000)
    tools: list[Literal["search", "similar_issues", "open_issue", "follow_relation"]] = Field(max_length=4)
    kinds: list[Literal["DECISION", "KNOWLEDGE", "TRIAGE"]] = Field(max_length=3)
    departments: list[TriageCandidate] = Field(default_factory=list, max_length=80)
    history: list[AgentDone] = Field(default_factory=list, max_length=6)
    remaining_steps: int = Field(ge=1, le=6)


class AgentProposal(BaseModel):
    kind: Literal["DECISION", "KNOWLEDGE", "TRIAGE"] | None
    decision: str
    reason: str
    type: Literal["COMPLAINT", "PROPOSAL", "REQUEST", "INQUIRY"] | None
    urgency: Literal["NORMAL", "HIGH", "URGENT"] | None
    department: str | None
    evidence: list[str]


class AgentStepResponse(BaseModel):
    mode: Literal["DUMMY", "MODEL"]
    model: str | None
    prompt_version_id: str
    action: Literal["TOOL", "FINAL"]
    tool: Literal["search", "similar_issues", "open_issue", "follow_relation"] | None
    argument: str | None
    proposal: AgentProposal | None
    flags: list[Literal["INJECTION_SUSPECTED", "OUTPUT_BLOCKED", "DROPPED_UNKNOWN_KEYS", "FORCED_FINAL"]]
