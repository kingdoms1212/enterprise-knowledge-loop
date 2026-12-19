# 업무 자동화 (Airflow · MLflow)

지금은 **붙일 자리와 설정값만** 있습니다. 설정을 켜지 않으면 정기 작업은 Core 스케줄러가 돌리고, 평가 기록은 DB(`eval.eval_runs`)에만 남습니다.

```
                 ┌──────── Airflow (정기·여러 단계 배치) ────────┐
                 │ 새벽 점검 DAG · 지식화 후보 DAG · 야간 평가 DAG │
                 └──────────────────┬───────────────────────────┘
                                    │ "이 작업 한 번 돌려" (Core 배치 실행 API, 서명)
                                    ▼
 브라우저 ─▶ Core ─ 업무 규칙·권한·잠금은 여기만 ─▶ PostgreSQL (원장)
               │  실시간 작업(파싱·색인·임베딩·그래프·배포)은 Core 작업자 그대로
               └─ 평가가 끝나면 지표만 ─▶ MLflow (추이 비교용, 판정 원장 아님)
```

| 원칙 | 이유 |
|---|---|
| Airflow는 "언제·어떤 순서로"만 정하고 Core를 부른다. DB에 직접 쓰지 않는다 | 권한·조직 잠금·멱등 처리가 Core 밖으로 새지 않게 |
| 실시간 작업은 Airflow로 옮기지 않는다 | 몇 초 단위 작업이라 Airflow 주기(분 단위)와 맞지 않음 |
| MLflow에는 숫자와 구성 이름만 보낸다 | 질문·문서·답변 본문과 사람 정보는 내보내지 않음 ([보안 전략](../docs/local-llm/llm-security-strategy.md) 원칙 6) |
| 판정의 원장은 DB | MLflow가 죽어도 평가 관문은 그대로 동작 |

| 설정 | 기본 | 뜻 |
|---|---|---|
| `EKL_BATCH_SCHEDULER` | `core` | `airflow`면 Core 안의 정기 스케줄러를 끄고 Airflow가 부를 때만 실행 |
| `EKL_MLFLOW_ENABLED` / `EKL_MLFLOW_TRACKING_URI` | `false` / | 켜면 아직 구현 전이라 Core 기동이 멈춤 |

자세한 구성: [airflow/](airflow/README.md), [mlflow/](mlflow/README.md)
