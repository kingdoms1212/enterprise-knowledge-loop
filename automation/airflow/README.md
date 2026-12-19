# Airflow 연결 설계

## Core 쪽에 있는 것

- `BatchJob`(이름 있는 정기 작업)과 `BatchJobs`(이름으로 찾기): `core/src/main/java/com/ekl/framework/batch/`
- 이름이 붙은 작업

| 이름 | 하는 일 | Core 스케줄러 기본 주기 |
|---|---|---|
| `no-reader-check` | 볼 사람이 없는 자료 찾기(조직별) | 매일 03:30 |
| `policy-graph-check` | 검색 조회표와 권한 원장 비교·복구 | 매일 03:50 |
| `knowledge-candidates` | 지식화 후보 감지 | 매시 |

- `EKL_BATCH_SCHEDULER=airflow`면 위 작업의 Core 쪽 시각 트리거가 꺼집니다. 작업 자체(`BatchJob`)는 남아서 Airflow가 부를 때 실행됩니다.

## DAG 구성 (다음 단계)

| DAG | 단계 | 비고 |
|---|---|---|
| `ekl_nightly_checks` | `no-reader-check` → `policy-graph-check` | 앞 단계가 실패하면 뒤 단계는 건너뛰고 알림 |
| `ekl_knowledge_candidates` | `knowledge-candidates` | 매시 |
| `ekl_nightly_eval` | 활성 파이프라인 평가 묶음 실행 → 결과를 MLflow로 | 평가 실행이 배치 작업으로 감싸진 뒤 |
| `ekl_source_ingest` | 외부 문서함 수집 → Core 문서 등록 API | 업무 자동화 단계 |

## Core 배치 실행 API (다음 단계)

- `POST /internal/batch/{name}`: Airflow 전용. 사람 세션이 아니라 Core–AI와 같은 HMAC 서명(키 ID·시각·본문 해시)으로 인증하고, 내부망에서만 받습니다.
- 응답: 처리 건수, 걸린 시간. 같은 작업이 이미 돌고 있으면 409(서버 여러 대에서도 한 번만, N중화의 이름 잠금 사용).
- DAG 코드는 이 API가 생긴 뒤에 만듭니다(없는 API를 부르는 코드를 미리 두지 않음).
