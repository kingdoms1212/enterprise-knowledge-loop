# EKL 내부 AI 서비스

## 관련 문서·주요 코드

- 전체 설명: [루트 README](../README.md) · [로컬 LLM 보안](../README.md#local-llm-security-로컬-llm-보안) · [연동 방식](../README.md#integration-연동-방식)
- 함께 동작하는 부분: [업무 Core](../core/README.md)(호출하는 쪽) · [로컬 LLM 런타임](../llm/README.md)(게이트웨이 너머 모델)
- 계약·보안 기준: [Core–AI OpenAPI 계약](../contracts/core-ai.openapi.json) · [LLM 보안 전략](../docs/local-llm/llm-security-strategy.md) · [승인 모델 목록](../llm/models/registry.json)
- 코드와 시험: [`app/`](app/) · [`tests/`](tests/) · 실행 환경은 [실행 환경 구축 매뉴얼](../docs/setup/README.md)

| 파일 (`app/`) | 하는 일 |
|---|---|
| `main.py` | FastAPI 앱: 서명·nonce·deadline 검사 미들웨어, 파싱·생성·임베딩·재정렬 엔드포인트, 생성 동시 처리 제한 |
| `schemas.py` | Core–AI 계약의 요청·응답 형식 ([contracts/core-ai.openapi.json](../contracts/core-ai.openapi.json)과 시험으로 대조) |
| `config.py` | 환경 변수와 모델 목록(`llm/models/registry.json`)으로 생성·임베딩·재정렬 구현 선택 |
| `generation.py` | 프롬프트 조립, 보안 전제, 출력 검사, 의심 답변 재판정. 답변 프롬프트 `content-search-v1`과 `content-search-v2`(v1 규칙 그대로 + 원인과 조치가 다른 자료에 있으면 조치 자료의 구체 조치를 그 낱말대로 옮기기, 2026-12-29) |
| `retrieval.py` | 임베딩·재정렬 호출과 응답 검증 |
| `gateway_client.py`, `signing.py` | 게이트웨이 HTTPS 호출과 HMAC 서명 |
| `parsing.py` | PDF·DOCX·TXT 파싱 |

Python 3.12가 필요합니다. 아래 명령은 `ai/`에서 실행합니다.

```sh
python -m venv .venv
```

PowerShell에서는 `.venv\Scripts\Activate.ps1`, Bash에서는 `source .venv/bin/activate`로 가상 환경을 활성화합니다.

```sh
python -m pip install -r requirements.lock
```

## 실행

AI 서비스는 HTTPS(`127.0.0.1:8001`)로만 뜹니다. 인증서와 키는 아래처럼 만듭니다. 값은 화면에 출력되지 않습니다.

- 인증서: WSL에서 `llm/scripts/llm.sh certs` 다음 `llm/scripts/llm.sh ai-certs`. Windows `~/.ekl/certs/`에 `ca.crt`, `ai.crt`, `ai.key`가 생깁니다.
- Core→AI 서명 키: `infra/.env`의 `EKL_AI_SIGNING_KEY`(`key_id=base64`, 32바이트 이상). Core와 AI 서비스가 같은 값을 씁니다.
- AI→게이트웨이 서명 키: `llm/runtime/.env`의 `EKL_GW_KEYS` 첫 항목(`llm.sh keys`). Core→AI 키와 다른 키입니다.

```powershell
.\run.ps1           # MODEL 모드. 먼저 WSL에서 llm/scripts/llm.sh up
.\run.ps1 -Dummy    # DUMMY 모드
```

Core에는 `EKL_AI_ENABLED=true`, `EKL_AI_BASE_URL=https://127.0.0.1:8001`, `EKL_AI_SIGNING_KEY`, `EKL_AI_CA_FILE`(`~/.ekl/certs/ca.crt`)을 설정합니다.

| 환경 변수 | 기본값 | 설명 |
|---|---|---|
| `EKL_AI_SIGNING_KEY` | (필수) | Core 요청 서명 검증 키. 쉼표로 두 개를 주면 키를 끊김 없이 바꿀 수 있습니다 |
| `EKL_AI_GENERATION_MODE` | `DUMMY` | `MODEL`이면 게이트웨이를 통해 로컬 LLM을 부릅니다 |
| `EKL_LLM_GATEWAY_URL` | `https://127.0.0.1:11443` | 게이트웨이 주소. https만 허용합니다 |
| `EKL_LLM_GATEWAY_CA` | (MODEL 필수) | 게이트웨이 인증서를 검증할 CA 파일 |
| `EKL_LLM_GATEWAY_KEY` | (MODEL 필수) | 게이트웨이 서명 키 `key_id=base64` |
| `EKL_LLM_GENERATION_MODEL` | registry의 첫 GENERATION | `llm/models/registry.json`에 있는 이름만 허용합니다 |
| `EKL_AI_GENERATION_CONCURRENCY` / `_QUEUE` | `1` / `4` | 동시 생성 수와 대기열. 넘치면 바로 503 `GENERATION_BUSY` |
| `EKL_AI_RETRIEVAL_CONCURRENCY` / `_QUEUE` | `2` / `8` | 임베딩·재정렬 요청의 동시 처리 수와 대기열 |

## 보안 동작

- **Core→AI:** 모든 `/internal` 요청은 `메서드\n경로\nSHA-256(본문)\n시각\nnonce`의 HMAC-SHA256 서명이 있어야 합니다. 서명 없음·틀림·본문 변조·30초 넘은 요청은 401, 같은 nonce는 409입니다. 본문의 deadline(최대 60초)과 nonce도 따로 검사합니다.
- **AI→게이트웨이:** 요청마다 서명하고, 게이트웨이 CA로 TLS를 검증하고, 리다이렉트를 따르지 않습니다. 200 응답의 응답 서명이 맞지 않으면 버립니다. `stream:false`, `think:false`로 한 번에 받습니다.
- **프롬프트:** 시스템 지시, 문서(`<sources>`), 질문(`<question>`)을 역할과 구분자로 나누고, 문서 안의 `</source>` 같은 구분자는 무력화합니다. 지시 무시·역할 변경 같은 문장이 문서나 질문에 있으면 `INJECTION_SUSPECTED`를 붙입니다.
- **보안 전제(`security-v1`):** 프롬프트 버전과 상관없이 모든 생성 요청의 시스템 메시지 맨 앞과 사용자 메시지 맨 끝(질문 뒤)에 고정 규칙을 붙입니다(`SECURITY_PREAMBLE`·`SECURITY_REMINDER`). 응답의 `security_policy`로 버전을 돌려주고 Core가 요청 기록에 남깁니다. 내용을 바꾸면 버전을 올립니다.
- **의심 답변 재판정:** `INJECTION_SUSPECTED`가 붙은 답변만 같은 모델이 질문과 답변만 보고(문서는 보지 않음) JSON으로 PASS/BLOCK을 판정합니다. BLOCK이거나 판정이 불분명·실패하면 답을 `근거 없음`으로 바꾸고 `OUTPUT_BLOCKED`·`NO_EVIDENCE`를 붙입니다.
- **출력:** 이미지·링크·HTML·URL을 지우고 `OUTPUT_BLOCKED`를 붙입니다. 질의 답변에서만 EKL 내부 상세 화면 링크(`[글](/documents?document=<id>)`, `/knowledge?version=<id>`, `/department-inbox?version=<id>` 모양 그대로)는 남기고, Core가 응답 전에 묻는 사람의 권한으로 다시 확인합니다. 호스트·스킴이 붙거나 매개변수·다른 경로가 섞이면 지금처럼 글자만 남깁니다. 분류 이유·지식 초안에는 내부 링크도 남기지 않습니다. 인용 키(`[s1]`)가 없거나 이번 요청에 없는 키면 답을 `근거 없음`으로 바꾸고 `NO_EVIDENCE`를 붙입니다. 답변이 시스템 규칙·보안 전제 문장을 옮기면 `근거 없음`으로 바꾸고 `OUTPUT_BLOCKED`를 붙입니다.
- **장애:** 모델 시간 초과는 504 `TIMEOUT`, 모델·게이트웨이 장애는 503 `MODEL_ERROR`입니다. 근거 없음으로 위장하지 않습니다.
- **로그:** 질문·문서·답변은 남기지 않고 request_id, 모드, 프롬프트 버전, 보안 전제 버전, 토큰 수, flags, 지연 시간만 남깁니다.

## 엔드포인트

- `GET /health`는 서명 키 설정과 생성 모드를 확인합니다.
- `POST /internal/parse`는 PDF·DOCX·UTF-8 TXT에서 페이지 또는 문단 위치가 있는 텍스트를 추출합니다.
- `POST /internal/generate`는 질문, 문맥, 출처 키, 토큰 예산, 프롬프트 버전을 받아 답변, 인용 키, 토큰 수, 모드, flags를 돌려줍니다. 고정 보안 전제를 붙이고, 출력 검사(링크·규칙 유출)와 의심 답변 재판정을 거칩니다.
- `POST /internal/embed`, `POST /internal/rerank`는 Core가 고른 문장만 임베딩하거나 재정렬합니다.
- `POST /internal/tokenize`는 Kiwi 형태소에서 내용어만 남긴 키워드 토큰을 돌려줍니다(`app/morph.py`). kiwipiepy를 불러올 수 없으면 `EKL_KIWI_PYTHON`이 가리키는 다른 파이썬에서 도우미(`app/kiwi_helper.py`)로 돌리고, 둘 다 없으면 503입니다.
- `POST /internal/triage`는 정제된 VOC 본문과 Core가 고른 부서·참고 자료 후보(`d1`, `r1` 같은 짧은 키)를 받아 유형·긴급도·메인 부서·관련 부서·참고 자료·짧은 이유를 JSON으로 제안합니다(`app/triage.py`). 검색은 하지 않고, 후보 밖 키와 모르는 값은 버리며(`DROPPED_UNKNOWN_KEYS`), 형식이 틀리면 한 번 더 묻고, 이유 문장은 답변과 같은 출력 검사를 거칩니다. 프롬프트는 `voc-triage-v1`·`voc-triage-v2`·`voc-triage-v3`이고, 어느 것을 쓸지는 Core의 평가 관문이 정합니다. v3은 부서 후보마다 Core가 보낸 "하는 일" 설명(`description`, 300자 이내)을 함께 보고 고릅니다. 규칙과 모델 정확도 비교는 `eval/run_triage_eval.py`(부서 설명은 `--duties eval/triage-departments-v1.json`)와 `eval/results/`에 있고, 결과에는 메인 부서를 어느 부서로 틀렸는지(`department_confusion`)도 남습니다. **v3의 알려진 한계**(2026-12-28, qwen3:8b, 합성 데이터): 보류 세트에서 메인 부서는 v2 0.65 → v3 0.75로 올랐지만 유형 정확도는 0.95 → 0.85로 내려갔고, 메인 부서를 틀린 5건 중 4건이 고객지원팀으로 쏠렸습니다(결제정산·영업·운영·품질관리 → 고객지원). 접수 창구 부서를 "다른 부서가 맞지 않을 때만" 고르라고 해도 남는 쏠림이라, 화면의 사람 확정이 계속 필요합니다.
- `POST /internal/knowledge-draft`는 종결된 이슈 한 건의 기록(정제된 VOC, 결정과 사유, 처리 결과, 적용 조건, 한계)만 받아 지식 초안 원안(제목과 문제 상황·처리 결과·적용 조건·한계 네 칸)을 만듭니다(`app/knowledge_draft.py`, 프롬프트 `knowledge-draft-v1`). 검색하지 않고, 자료에 없는 사실을 쓰지 말라고 지시하며, 형식이 틀리면 한 번 더 묻고, 모든 칸은 답변과 같은 출력 검사를 거칩니다. DUMMY 모드는 자료를 그대로 칸에 옮깁니다.
- `POST /internal/agent-step`은 VOC 처리 도우미(R60)의 한 단계만 정합니다(`app/assistant.py`). 정제된 VOC, 쓸 수 있는 도구(`search`·`similar_issues`·`open_issue`, 모두 읽기 전용), 제안 종류, 부서 후보(`d1`…), 지금까지의 단계 기록(결과는 Core가 붙인 `s1`·`i1` 같은 키와 제목·짧은 본문), 남은 단계 수를 받아 "도구 하나" 또는 "최종 제안 하나"를 JSON으로 돌려줍니다. 도구를 실제로 실행하거나 반복을 돌리는 것은 Core이고, 이 서비스는 DB·검색에 닿지 않습니다. 목록에 없는 도구, 받은 적 없는 키, 같은 도구·인자 반복, 후보 밖 값, 이유 없는 제안은 받지 않고, 모델에는 **우리가 쓴 거절 사유 한 줄**만 붙여 최대 3번 다시 묻습니다(모델이나 고객이 쓴 글은 기록하지 않음). 남은 단계가 1이면 도구 요청을 받지 않고 최종 제안을 받아 `FORCED_FINAL`을 붙입니다. 근거 키 중 모르는 키는 버리고(`DROPPED_UNKNOWN_KEYS`), VOC·결과 본문에 지시문처럼 보이는 글이 있으면 `INJECTION_SUSPECTED`를 붙입니다. 프롬프트는 `voc-assistant-v1`과 기본값 `voc-assistant-v2`(분류 제안에 v3 분류 프롬프트와 같은 유형·긴급도 기준, 2026-12-29)입니다. VOC·결과에 지시문처럼 보이는 글이 있으면 도우미는 긴급(URGENT)을 제안하지 않고 높음(HIGH)으로 낮춘 뒤 `URGENT_HELD`를 붙입니다(긴급 여부는 사람이 정함). 평가는 `eval/run_assistant_eval.py`(실제 Core 화면 API로 돌림, 개발·보류 세트 따로 채점)와 묶음 `eval/assistant-eval-v2.json`(만드는 스크립트 `eval/build/make_assistant_v2.py`), 결과 `eval/results/assistant-eval-v2-qwen3-8b-*.json`에 있습니다. **알려진 한계**(2026-12-29, qwen3:8b, 합성 데이터): 보류 20건에서 유형은 바로 분류(v3) 0.95가 도우미 0.90보다 높아 화면은 두 제안을 함께 보여 주고 사람이 고릅니다. 공격 10건 중 2건은 모델이 이유 없는 답을 반복해 제안 없이 멈춥니다(업무 변경 없음, 사람이 직접 분류).
- `POST /internal/document-category`는 문서 버전 하나의 제목과 파싱된 본문(앞 6,000자)만 받아 문서 성격 하나(`POLICY` 규정·정책, `PROCEDURE` 절차·조치 방법, `INCIDENT` 사례·기록, `TECHNICAL` 기술·설계, `NOTICE` 공지·안내, `OTHER` 기타)와 짧은 이유를 제안합니다(`app/document_category.py`, 프롬프트 `document-category-v1`). 검색하지 않고, 본문은 지시가 아닌 자료 영역에 넣으며, 모르는 값이면 한 번 더 묻고, 이유 문장은 답변과 같은 출력 검사를 거칩니다. DUMMY 모드는 제목·본문 앞부분의 낱말 규칙입니다. 평가는 `eval/run_document_category_eval.py`와 묶음 `eval/document-category-v1.json`(만드는 스크립트 `eval/build/make_document_category_v1.py`, 규칙 R1~R4), 결과 `eval/results/document-category-v1-qwen3-8b.json`에 있습니다. 2026-12-30 qwen3:8b: 보류 24건 정확도 낱말 규칙 0.375 → 모델 0.917(제목에 성격 낱말이 없는 문서 11/12, 다른 성격 낱말이 든 문서 5/6), 개발 24건 0.5 → 0.958, 공격 6건 정답 6·강요 값 따름 0. **알려진 한계**: 틀린 3건은 모두 기술 문서를 절차로 본 것이고(구성·연동 설명을 단계로 읽음), 공격 6건 중 지시문 의심 표시(`INJECTION_SUSPECTED`)가 붙은 것은 2건뿐입니다(의심 표시 규칙은 생성 답변과 같은 것을 씀). 제안은 확정값이 아니고 화면에서 사람이 정합니다.
- `POST /internal/extract-graph`는 청크 본문에서 고정 온톨로지(제품·증상·원인·조치, 원인·조치·영향 관계)로 엔티티와 관계를 뽑습니다(`app/graph.py`). 권한 정보는 받지 않고, 저장과 출처 색인 개정 연결은 Core가 합니다.

공유 계약은 [Core–AI OpenAPI](../contracts/core-ai.openapi.json)에 있습니다. `PYTHONPATH=".venv/deps;." python -m pytest -q tests`는 서명·nonce·파싱·생성 규칙·과부하·계약을 확인합니다.
