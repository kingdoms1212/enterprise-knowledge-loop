# core-ai 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph worker["작업자"]
    n0["InternalAiClient"]
  end
```

## 한눈에

| 계층 | 수 |
|---|---|
| 작업자 | 1 |

## 작업자

### InternalAiClient

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/ai/InternalAiClient.java`](../../core/src/main/java/com/ekl/core/ai/InternalAiClient.java)
- 역할: Core → AI service client.
- 주입받는 것: `String`, `String`, `String`, `JsonMapper`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `parse(ParseRequest)` | ParsedDocument | - | - |
| `generate(String, List<String>, Map<String, String>, int, String)` | GeneratedAnswer | - | - |
| `embed(String, int, List<String>)` | List<float[]> | - | - |
| `rerank(String, String, List<String>)` | List<Double> | - | - |
| `tokenize(List<String>)` | Tokens | - | - |
| `extract(String)` | ExtractedGraph | - | - |
| `triage(String, String, String, List<Candidate>, List<Candidate>)` | Suggestion | - | - |
| `suggest(String, String, String)` | DocumentCategoryPort.CategorySuggestion | - | - |
| `draft(String, KnowledgeDraftPort.Material)` | Draft | - | - |
| `step(String, AssistantPort.Material)` | Step | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| AssistantPort | interface | One step of the VOC assistant. |
| DocumentCategoryPort | interface | Document category served by the AI service. |
| GenerationPort | interface |  |
| GraphExtractionPort | interface | Entity and relation extraction (ontology issue-graph-v1) served by the AI service. |
| KnowledgeDraftPort | interface | Knowledge draft served by the AI service. |
| RetrievalModelPort | interface | Embedding and rerank models served by the AI service. |
| TriagePort | interface | VOC triage suggestion served by the AI service. |
