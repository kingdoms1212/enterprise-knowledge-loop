# EKL Web

React와 TypeScript로 구현한 EKL 업무 화면입니다. Vite의 개발 서버에서 `/api/v1`을 Core로 프록시합니다.

## 관련 문서·주요 코드

- 프론트엔드 상세: [코드 구조·설계 원칙·스타일 가이드](docs/FRONTEND_GUIDE.md) · [화면과 서버 통신 구조 그림](docs/frontend-communication.png)
- 전체 설명: [루트 README](../README.md) · [실행 화면](../docs/screenshots/) · [최종 화면 시안](../design/final-ekl/)
- 함께 동작하는 부분: [업무 Core](../core/README.md)(`/api/v1` API) · [내부 AI 서비스](../ai/README.md) · [로컬 LLM 런타임](../llm/README.md)
- 코드와 시험: [`src/pages/`](src/pages/) · [`e2e/`](e2e/) · 실행 환경은 [실행 환경 구축 매뉴얼](../docs/setup/README.md)

## 로컬 실행

Core를 로컬에서 시작한 뒤 `web/`에서 실행합니다.

```powershell
npm ci
npm run dev
```

- 업무 화면은 `https://localhost:5173/`에서 엽니다.
- 개발 서버는 Secure 세션 쿠키를 사용하기 위해 로컬 HTTPS로 실행합니다. 최초 접속에는 Vite의 로컬 인증서가 표시될 수 있습니다.
- Core 주소의 기본값은 `http://127.0.0.1:8080`입니다. 다르면 Vite를 실행하기 전에 `EKL_CORE_URL`을 지정합니다. `VITE_ORGANIZATION_ID`를 지정하면 로그인 폼의 조직 ID를 미리 채웁니다.

## 화면 구성

| 화면 | 폴더 (`src/pages/`) | 하는 일 |
|---|---|---|
| 로그인·업무 소속 선택 | `login`, `assignment-selection`, `auth` | 사번 로그인, 발령 선택·전환, 로그아웃 |
| 업무 현황·내 업무 | `main`, `my-work` | 내 담당 이슈·결재·부서 작업 |
| VOC 이슈 | `issues` | 반입, AI 분류 제안 검토와 확정, 담당·연결·협업, 종결과 "지식으로 남기기" |
| 지식 | `knowledge-workspace`, `department-inbox` | AI 초안 검토, 합의·승인·게시, 부서 지식함 |
| 문서함 | `document-library` | 폴더 탐색, 업로드 전 권한 미리보기, 버전 게시·회수 |
| 문서·지식 질의 | `document-query` | 권한 안 검색과 로컬 LLM 답변, 인용 근거, 답변 피드백 |
| 운영 관리 | `operations` | 파이프라인·평가 관문(공격 시험 포함), 검색 검증(추적), 긴급 열람, 볼 수 있는 사람이 없는 자료, 정책 변경 승인, 조직 승계 |

`npm run build`는 `dist/`에 배포 파일을 만듭니다. 운영에서는 같은 출처에서 정적 파일을 주고 `/api/v1`을 Core로 프록시하며,
`/documents` 같은 직접 진입 경로는 SPA 엔트리로 연결합니다.

## 시험

| 명령 | 내용 |
|---|---|
| `npm test` | 작업 탭 상태 관리 단위 시험 (Vitest) |
| `npx playwright test e2e/web.spec.ts` | Core API를 모의한 화면 흐름 시험과 접근성(axe) 검사 |
| `npm run test:live` | 실제 Core·AI·로컬 LLM과 연결한 대표 흐름 (`EKL_LIVE_URL`, `EKL_LIVE_PASSWORD`) |
| `e2e/eval-gate.spec.ts` | 평가 관문과 생성 단계 공격 시험 (실제 연결) |
| `e2e/load.spec.ts` | 동시 질문 부하 측정 (`EKL_LOAD_LEVELS`, 기본 1,4,8) |
