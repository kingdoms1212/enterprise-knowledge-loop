# 실제 실행 화면 (2026-12-07)

로컬 전체 스택(`scripts/local-stack.ps1`: Core, AI 서비스, 로컬 LLM qwen3:8b, Web)을 띄우고 `web/e2e/live.spec.ts` 실제 연동 점검(9/9 통과)이 진행 중에 찍은 화면이다. 모의 응답 없이 실제 API와 로컬 모델 답변이다. 1440×900, 2배 해상도. 빈 점검 DB에서 찍어 점검용 구분값은 붙이지 않았다.

## 주요 화면 5개 (이력서·소개용)

1. `03-triage.png` AI 분류 제안 검토: AI가 유형·긴급도·메인 부서를 제안하고 담당자가 확정
2. `07a-drafter.png` AI 지식 초안 검토: 담당자가 AI 초안을 확인·보완해 올림 (본문은 캡처용 예시)
3. `07b-approver.png` 지식 승인: 원래 이슈 처리 결과와 AI 초안을 대조해 승인·게시
4. `08-query.png` 문서·지식 질의: 로컬 LLM 답변과 인용 근거(문서와 승인된 공식 지식)
5. `08-no-evidence.png` 같은 질문도 권한 밖이면 근거 없음 (권한 누출 없음)

## 전체 목록

| 파일 | 화면 | 계정·소속 |
|---|---|---|
| 00-main.png | 업무 현황 | 00101 고객지원팀 |
| 03-triage.png | VOC 이슈 접수·분류 확정 | 00101 |
| 04-in-progress.png | 이슈 처리(메인 부서 결정, 협업 대기) | 00101 |
| 05-collab-view.png | 관련 부서 협업 요청 처리 | 관련 부서 |
| 06-closed.png | 지식으로 남기기 종결 | 00101 |
| 07a-drafter.png | 지식 초안 작성 | 00101 |
| 07b-agreement.png | 관련 부서 합의 | 관련 부서 |
| 07b-approver.png | 승인자 승인·게시 | 승인자 |
| 07c-distribution.png | 게시 지식 추가 배포(공유 범위 안) | 승인자 |
| 08-query.png | 문서·지식 질의, 로컬 LLM 답변과 인용 근거 | 00101 |
| 08-no-evidence.png | 권한 밖 문서는 근거 없음 | 00105 영업팀 |
| 02-work-sales.png | 내 업무 | 00105 영업팀 |
| 09-inbox.png | 부서 지식함 | 수신 부서 |
| 10-documents.png | 문서함(업로드·파싱 완료) | 00101 |
| 11-operations.png | 운영 관리 | 운영 관리자 |
| 12-search-trace.png | 검색 검증(추적): 질문별 단계 레인과 그래프, 모델 재정렬 순위 이동, 지금 읽을 수 없는 출처는 "열람 권한 없음" (2026-12-09 모델 파이프라인으로 다시 찍음) | 00104 운영팀 |
| 13-eval-gate.png | 파이프라인·평가 관문: HOLDOUT 평가 통과 후 demo-v2-model 활성화 (2026-12-09 추가, `e2e/eval-gate.spec.ts`) | 00104 운영팀 |
| 14-injection-eval.png | 파이프라인·평가 관문: 생성 단계 공격 시험(INJECTION) 실행 이력, 공격 성공·문서 도달·의심 표시·출력 검사로 지움 (2026-12-09 추가, `e2e/eval-gate.spec.ts`) | 00104 운영팀 |
| 15-graphrag-trace.png | 검색 검증(추적): 지식그래프 1단계로 더한 후보 "지식그래프 1단계 (검색 결과와 연결된 자료)" (`e2e/graph-multihop.spec.ts`) | 00104 운영팀 |
| 16-graphrag-answer.png | 멀티홉 질문 답변: 그래프로만 찾은 조치 문서를 인용 (`e2e/graph-multihop.spec.ts`) | 00104 운영팀 |

다시 찍기: 스택을 띄운 뒤 `web`에서 `EKL_LIVE_URL=https://localhost:5173`, `EKL_LIVE_PASSWORD`(web/.env.local), `EKL_SHOTS=<폴더>`를 주고 `npm run test:live`.
