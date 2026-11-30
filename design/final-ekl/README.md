# EKL 웹 디자인 최종 시안 (VOC 이슈 1:1 구조)

## 1. 디자인 방향 설명

이 시안은 **방향 1(슬레이트 레일)의 단단한 색감 체계**와 **방향 2(세이지 스트럭처 스튜디오)의 명쾌한 레이아웃 구조**를 결합하고, 기존에 채택했던 **업무 현황 메인 화면(`00-main.html`)**을 새로운 **VOC 1건 = 이슈 1건** 모델에 맞춰 통합한 엔터프라이즈 AI 업무 시스템 디자인입니다. 좌측의 짙은 슬레이트 내비게이션(`#111827`)과 딥 인디고 주요 버튼(`#2B3E9E`)으로 실제 사내 업무 도구의 신뢰감을 세우고, 보라색(`#5B21B6` / `#F5F3FF`)을 오직 내부 AI·AI 제안·AI 초안 표식에만 배정해 사람 확정 정보와 즉각 구분되도록 설계했습니다. 상단 헤더는 열린 작업 탭·빠른 검색·업무 소속 선택을 한 줄로 통합해 수직 작업 공간을 극대화했으며, `S01 내 업무`의 전체 너비 이슈 테이블(3단계 진행 점 포함)과 `S02 VOC 이슈`의 문서형 처리 스트림 + 우측 도킹 속성 인스펙터 구조로 `"Case"` 없는 일관된 이슈 처리·지식화 순환을 구현했습니다.

---

## 2. 디자인 토큰 표 (`tokens.css`)

| 토큰 이름 | 값 | 용도 |
|---|---|---|
| `--color-rail-bg` / `--color-rail-surface` | `#111827` / `#1e293b` | 좌측 슬레이트 레일 배경 / 활성 메뉴 면 |
| `--color-rail-ink` / `--color-rail-muted` | `#f8fafc` / `#94a3b8` | 좌측 레일 본문·활성 텍스트 / 비활성 텍스트 |
| `--color-canvas` / `--color-surface` | `#f4f6f9` / `#ffffff` | 작업 영역 바탕 / 카드·패널·입력 표면 |
| `--color-surface-subtle` / `--color-surface-selected` | `#f8fafc` / `#eef2ff` | 보조 배경·표 헤더 / 선택 행 강조 |
| `--color-border` / `--color-border-strong` | `#dce3ec` / `#c2cddb` | 카드·구분선 1px 테두리 / 입력·보조 버튼 테두리 |
| `--color-ink` / `--color-ink-secondary` / `--color-ink-muted` | `#0f172a` / `#334155` / `#475569` | 제목·본문 / 보조 본문 / 메타 텍스트 (WCAG AA >= 4.5:1) |
| `--color-primary` / `--color-primary-hover` | `#2b3e9e` / `#21307e` | 화면당 1개 Primary CTA 및 현재 진행 단계 |
| `--color-ai-ink` / `--color-ai-bg` / `--color-ai-border` | `#5b21b6` / `#f5f3ff` / `#ddd6fe` | 내부 AI · AI 제안 · AI 초안 전용 표식 |
| `--color-success-ink` / `--color-success-bg` | `#166534` / `#ecfdf5` | 완료 · 게시 · 평가 PASS |
| `--color-warning-ink` / `--color-warning-bg` | `#92400e` / `#fffbeb` | 분류 대기 · 승인 대기 · 권한 변경 안내 |
| `--color-danger-ink` / `--color-danger-solid` | `#991b1b` / `#b91c1c` | 반려 · 폐기 · 평가 FAIL · 오류 |
| `--color-scope-ink` / `--color-scope-bg` | `#1e40af` / `#eff6ff` | 공유 범위 칩 (전사 / 부서 / 관계자) |
| `--color-security-ink` / `--color-security-bg` | `#7c2d12` / `#fff7ed` | 보안등급 칩 (공개 / 사내 / 대외비 / 제한) |
| `--color-link-dup-*` / `rel-*` / `pre-*` / `cause-*` | 주황 / 파랑 / 보라 / 빨강 계열 | 이슈 연결 4종 (중복 / 관련 / 선행 / 원인) |
| `--font-sans` | `"Pretendard", "Noto Sans KR", "Malgun Gothic", sans-serif` | 시스템 기본 글꼴 (외부 CDN 없음) |
| `--text-xs` / `sm` / `base` / `md` / `lg` / `xl` | `12 / 13 / 14 / 15 / 17 / 20px` | 메타 / 표·보조 / 본문(14px 이상) / 카드 제목 / 화면 제목 |
| `--space-1` … `--space-8` | `4 / 8 / 12 / 16 / 20 / 24 / 32px` | 4px 기준 간격 스케일 |
| `--radius-sm` / `md` / `lg` / `pill` | `6 / 8 / 12 / 999px` | 작은 컨트롤 / 입력·버튼 / 카드 / 칩 |
| `--shadow-sm` / `--shadow-modal` | `0 1px 2px rgba(15,23,42,.05)` / `0 12px 28px rgba(15,23,42,.16)` | 카드 미세 입체감 / 대화상자 |
| `--rail-width` / `--header-height` / `--control-height` | `216px` / `52px` / `40px` | 좌측 레일 / 통합 상단 헤더 / 최소 클릭 영역(40px) |

---

## 3. 화면별 주요 결정 한 줄 (요청서 6.3)

| # | 파일 | 화면 | 사용자의 주요 결정 및 Primary 버튼 |
|---|---|---|---|
| 0 | `00-main.html` | 업무 현황 (메인) | 처리 예정 VOC 이슈·승인 대기·게시 지식을 한눈에 파악하고 즉시 질의 (**내부 AI 질문**) |
| 1 | `01-login-assignments.html` | 로그인 · 업무 소속 선택 | 사번 인증 후 본직·겸직 중 현재 일할 업무 소속 확정 (**이 소속으로 시작**) |
| 2 | `02-work.html` | S01 내 업무 | AI 제안 대기·평가 관문 확인 후 다음 할 일이 있는 이슈 진입 (**이슈 열기**) |
| 3 | `03-issue-triage.html` | S02 VOC 이슈 (분류 전) | AI 분류 제안·중복 후보 검토, 변경 시 사유 입력 후 처리 상태로 전환 (**분류 확정**) |
| 4 | `04-issue-in-progress.html` | S02 VOC 이슈 (처리 중) | 협업 회신·이슈 연결 확인 후 처리 결과·종결 유형·지식으로 남기기 결정 (**종결**) |
| 5 | `05-issue-collab-view.html` | S02 관련 부서 시점 | 관련 부서가 원인 분석과 회신을 제출(종결 영역 미노출) (**완료·회신**) |
| 6 | `06-issue-closed.html` | S02 종결 후 | 종결 결과·중복 이슈 확인 후 지식화 꼬리 단계로 이동 (**초안 확인하고 올리기**) |
| 7a | `07-knowledge-drafter.html` | S04 지식 승인 (담당자) | AI 초안 본문 편집·공식 근거 체크·승인 경로 확인 후 상신 (**올리기**) |
| 7b | `07-knowledge-approver.html` | S04 지식 승인 (승인자) | 원래 이슈 처리 결과와 초안을 나란히 대조해 공식 게시 확정 (**승인하고 게시**) |
| 8a | `08-query-evidence.html` | S05 문서·지식 질의 (근거 있음) | 권한 내 게시 문서·공식 지식 근거(`[1]` 인용) 확인 및 질의 (**질문하기**) |
| 8b | `08-query-no-evidence.html` | S05 문서·지식 질의 (근거 없음) | 권한 없는 자료 흔적 없이 근거 없음 확인 후 재질의 (**질문하기**) |
| 8c | `08-query-acl-changed.html` | S05 문서·지식 질의 (권한 변경) | 변경된 권한 범위 기준으로 재색인 없이 즉시 재질의 (**다시 질문하기**) |
| 9 | `09-department-inbox.html` | S09 부서 지식함 | 배포된 공식 지식 본문 확인 후 열람 확인 기록 저장 (**열람 확인**) |
| 10 | `10-documents.html` | S14 문서함 | 폴더 권한 상속·규칙 출처 확인 및 적용 권한 미리보기 후 문서 등록 (**업로드**) |
| 11 | `11-operations.html` | 운영 관리 | 평가 관문 PASS 구성 활성화, 긴급 열람 승인·회수, 권한자 없는 자료 승계 (**v4 활성화**) |
| 12 | `12-components.html` | 공통 컴포넌트 시트 | 버튼·상태 칩·분리된 공유 범위/보안등급·진행 표시·승인 경로·대화상자 표준 확인 |
