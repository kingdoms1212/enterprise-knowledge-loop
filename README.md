# enterprise-knowledge-loop

> **Human-Verified Enterprise AI Knowledge Platform**

`enterprise-knowledge-loop`는 사내 문서와 VOC 처리 과정에서 생기는 의견·판단·조치·결과를
사람이 검증한 기업 지식으로 바꾸고, 사용자의 권한 범위 안에서 AI가 검색·답변에 쓰도록 하는
Enterprise AI Knowledge Platform입니다.

사내 문서에 바로 묻는 **문서 LLM**과 **VOC RAG 파이프라인**을 하나의 로컬 RAG·LLM 기반 위에 구축하고,
기업 권한(ACL)을 검색과 AI 답변까지 그대로 적용합니다. 권한이 바뀌면 재색인 없이 다음 질문부터 반영됩니다.
외부 AI API는 쓰지 않습니다.

**Document / VOC Issue → AI Assist → Human Decision → Outcome → Knowledge → ACL-aware RAG → Reuse**

## Current Status

**1차 구현 완료 · 로컬 LLM 연동 확인.** 업무 Core, 내부 AI 서비스, 로컬 LLM 런타임, Web이 한 PC에서 함께 동작하고,
대표 흐름을 실제 API와 로컬 모델로 끝까지 실행했습니다(Web 실제 연동 점검 9/9 통과).

| 영역 | 상태 |
|---|---|
| VOC 이슈 | VOC 한 건 = 이슈 한 건. 반입·정제·AI 분류 제안 → 같은 이슈에서 분류 확정 → 관련 부서 협업 → 종결, 이슈 연결(중복·관련·선행·원인), 유사 이슈 후보 |
| 지식화 | 종결 옵션 "지식으로 남기기" → AI 초안 → 협업한 부서 합의 → 승인하고 게시 → 부서 배포, 지식 개정 |
| 문서 LLM | 문서함 업로드·파싱·게시, 폴더 권한 상속, 권한 사전 필터 하이브리드 검색(FTS + pgvector, RRF), 로컬 LLM 답변과 인용 근거 |
| 권한 | 부서 기본 템플릿 + 상속 + 객체 예외, 넓히는 변경의 독립 승인, 긴급 열람, 볼 수 있는 사람이 없는 자료 관리 |
| 로컬 LLM | Ollama(qwen3:8b 생성, bge-m3 임베딩)를 격리 네트워크에 두고 서명 검증 게이트웨이로만 호출, GPU 실행 |
| 남은 일 | 검색 품질 튜닝(현재 어절 단위 토큰 → 형태소 분석), 평가셋 관문 운영, GraphRAG(VOC 이슈 그래프) |

## Screenshots

로컬 전체 구성을 띄워 실제 API와 로컬 모델로 찍은 화면입니다(가상 시연 데이터). 전체 15장은 [docs/screenshots](./docs/screenshots/)에 있습니다.

| AI 분류 제안 검토(분류 확정) | AI 지식 초안 검토 |
|---|---|
| ![AI 분류 제안 검토](./docs/screenshots/03-triage.png) | ![AI 지식 초안 검토](./docs/screenshots/07a-drafter.png) |
| **지식 승인(승인하고 게시)** | **문서·지식 질의(로컬 LLM 답변과 인용)** |
| ![지식 승인](./docs/screenshots/07b-approver.png) | ![문서·지식 질의](./docs/screenshots/08-query.png) |

같은 질문을 권한이 없는 다른 부서 사용자가 하면 근거 문서의 흔적 없이 "근거 없음"으로 답합니다([08-no-evidence](./docs/screenshots/08-no-evidence.png)).

## Architecture

![전체 아키텍처](./architecture/architecture@2x.png)

```
Web ─▶ Reverse Proxy ─▶ Spring Core ─HTTPS+HMAC─▶ AI 서비스(FastAPI) ─HTTPS+HMAC─▶ 검증 게이트웨이 ─▶ Ollama
                         │  권한 판단·검색 실행                                          (격리 네트워크, 포트 미공개)
                         └▶ PostgreSQL(업무 원장 + pgvector + FTS)
```

- **권한 판단은 Core만 합니다.** AI 서비스와 DB는 권한을 판단하지 않고, 검색 SQL에 Core가 계산한 허용 ACL을 사전 필터로 넣습니다. 청크에는 권한 사본 없이 `acl_id`만 두므로 권한 변경은 재색인 없이 반영됩니다.
- **모델 호출은 두 번 서명합니다.** Core→AI 서비스, AI 서비스→게이트웨이 구간 모두 본문 해시·시각(±30초)·일회용 값(재전송 거부)을 서명하고 응답도 서명합니다. 게이트웨이는 허용 목록 밖 모델과 관리 API를 막습니다.
- **모델 출력을 믿지 않습니다.** 외부 링크는 지우고, 없는 근거를 인용하면 근거 없음으로 처리하며, 문서 속 지시문 의심을 표시하고, Core가 인용·권한을 다시 검사한 뒤 응답합니다.

로컬 LLM 구성과 보안 전략: [docs/local-llm](./docs/local-llm/), 구성 재현: [llm/README.md](./llm/README.md)

## Tech Stack

| 영역 | 구성 |
|---|---|
| 업무 Core | Java 21 / Spring Boot, Modular Monolith, Flyway, Testcontainers 통합 시험 |
| AI Service | Python / FastAPI, 내부 전용(파싱·정제·분류 제안·임베딩·생성) |
| 데이터·검색 | PostgreSQL 16 하나에 업무 원장 + pgvector + FTS, RRF 결합 |
| 로컬 모델 | Ollama(qwen3:8b, bge-m3), sha256 검증 반입, WSL2 Docker GPU 컨테이너 |
| 웹 | React / TypeScript, Playwright e2e(접근성 axe 포함) |
| 개발 장비 | RTX Spark N1X PC(통합 메모리 64GB), Windows 11 ARM64 + WSL2 |

## Run Locally

사전 구성(한 번): `.\llm\scripts\setup-windows.ps1` (WSL 메모리·GPU 런타임·모델 반입·인증서·서명 키, 자세한 내용은 [llm/README.md](./llm/README.md) 6장)

```powershell
.\scripts\local-stack.ps1           # WSL → LLM 런타임(GPU 확인) → DB → AI 서비스 → Core → Web
.\scripts\local-stack.ps1 -Status   # 상태 확인
.\scripts\local-stack.ps1 -Stop     # 종료(DB·LLM 컨테이너와 데이터는 남김)
```

모델 가중치·이미지·인증서·서명 키는 저장소에 넣지 않고 재현 스크립트가 다시 만듭니다.

## Repository Structure

```text
enterprise-knowledge-loop/
├─ core/            # 업무 Core (Spring)
├─ ai/              # 내부 AI 서비스 (FastAPI)
├─ llm/             # 로컬 LLM 런타임: 검증 게이트웨이, Ollama compose, 모델 목록, 구성 스크립트
├─ web/             # Web (React / TypeScript)
├─ contracts/       # Core–AI 계약(OpenAPI)
├─ infra/ scripts/  # 로컬 실행 구성
├─ docs/            # 컨셉서, 실행 화면, 로컬 LLM 구성·보안 문서
├─ design/          # 최종 화면 시안(final-ekl)과 로고
└─ architecture/    # 시스템 구성도와 생성 스크립트
```

- [Concept & Composition](./docs/Enterprise_Knowledge_Loop_Concept_and_Composition_v1.md): 문제 정의, 업무 흐름, 보안 원칙, MVP와 시연 범위
- [최종 화면 시안](./design/final-ekl/): VOC 이슈 1:1 구조 기준 15개 화면과 공통 컴포넌트

## Core Concept

- VOC 한 건 = 이슈 한 건 (Redmine·Jira식 이슈 모델, 이슈 연결)
- Human-in-the-loop AI: AI는 제안, 사람이 확정
- 지식화는 종결 옵션, 승인된 결과만 공식 지식
- ACL-aware Retrieval: 검색 이전 권한 사전 필터, 재색인 없는 권한 반영
- Local / Private AI: 외부 AI 호출 0건, 서명 검증 게이트웨이
- Knowledge Lifecycle & Versioning, 부서 배포와 재사용
- Folder-based Document Permission, 긴급 열람과 감사

## Security Direction

- Default Deny, 역할·부서·고객·프로젝트·보안등급 기반 접근 제어, 객체별 ACL
- 권한 없는 자료는 AI 문맥·출처·화면 어디에도 들어가지 않음(제목·ID·건수도 비노출)
- 원문은 이슈 안의 원문 영역에 두고 원문 열람 권한(READ_RAW)으로만 공개, 기본 표시는 정제문
- 관련 부서 협업과 문서 권한 확대를 분리, 지식 배포는 권한 부여가 아님
- 지식 기안자와 승인자 분리, 접근·변경·승인과 AI 실행 이력 추적

## Project Message

> 기업 문서를 AI로 검색하는 데서 끝나지 않고,
> 업무 과정에서 새롭게 생긴 판단과 처리 결과까지 사람이 검증한 지식으로 만들고 다시 업무에 활용합니다.
>
> AI는 사용자의 현재 권한 안에서만 일하고,
> 판단은 사람이 확정하며,
> 검증된 결과만 기업의 공식 지식이 됩니다.
