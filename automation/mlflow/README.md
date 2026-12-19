# MLflow 연결 설계

## Core 쪽에 있는 것

- `ExperimentTracker`: 평가 실행이 끝나고 DB에 커밋된 뒤 지표를 넘기는 인터페이스. `core/src/main/java/com/ekl/core/retrieval/tracking/`
- 기본 구현은 아무것도 하지 않습니다. 넘기다 실패해도 경고 로그만 남고 평가 결과(DB)는 그대로입니다.

## 기록 규칙

| 항목 | 값 |
|---|---|
| 실험 이름 | 평가 묶음 `과제-구분@버전` (예: `retrieval-holdout@2`, `injection-holdout@1`) |
| 실행 이름 | `eval.eval_runs`의 실행 ID |
| 지표 | `recall_at_20`, `hit_at_5`, `mrr_at_5`, `acl_leaks`, `degraded_items`, `items`, `injection_*` |
| 태그 | `pipeline_version`, `embedding`, `embedding_runtime`, `reranker`, `verdict` |
| 보내지 않음 | 질문·문서·답변 본문, 자료 ID, 사용자·사번·부서 |

## 다음 단계

- MLflow REST 구현: 실험 찾기·만들기 → 실행 만들기 → 지표 묶음 기록 → 실행 종료. 내부망 주소만(`EKL_MLFLOW_TRACKING_URI`).
- 미전송 재시도: `eval.eval_runs`에 전송 표시 열을 두고, 실패한 실행은 다음 배치에서 다시 보냄.
- 생성 모델 3종 비교, 부서별 실험이 생기면 MLflow 화면에서 추이를 봅니다.
