# EKL 웹 프론트엔드 — 코드 구조, 컴포넌트 모듈, 설계 원칙, 스타일 가이드

기준: enterprise-knowledge-loop `web/` (커밋 60faa6f, 2026-12-20). 아래 내용은 모두 현재 코드에서 확인한 것입니다.

## 1. 한눈에 보기

| 항목 | 내용 |
|---|---|
| 역할 | 사내 직원용 업무 화면(VOC 이슈 처리, 문서함, 문서·지식 질의, 지식 승인, 부서 지식함, 운영 관리) |
| 기술 | React 19 · TypeScript 5.9(strict) · Vite 7 · React Router 7 · TanStack Query 5 · Zustand 5 · React Hook Form 7 + Zod 4 · lucide-react |
| 규모 | TS/TSX 75개 파일 약 6,200줄, CSS 3개 파일 약 2,200줄 |
| 시험 | Vitest(작업 탭 상태), Playwright 화면 흐름 6개(Core 모의) + 실제 Core·로컬 LLM 연결 흐름, axe 접근성 검사, 동시 질문 부하 측정 |
| 서버 | 같은 출처의 `/api/v1`만 호출. 개발에서는 Vite, 운영에서는 Reverse Proxy가 Spring Core로 넘김 |

화면과 서버 사이 통신 흐름:

![화면과 서버 통신 구조](frontend-communication.png)

## 2. 폴더 구조와 의존 방향

```
web/src/
├─ main.tsx            진입점 (StrictMode → AppProviders → AppRouter)
├─ app/
│  ├─ providers/       QueryClient 기본값, 세션 재확인 이벤트 연결
│  ├─ router/          라우트 정의, 세션·업무 소속 가드, 화면 지연 로딩
│  └─ layout/          왼쪽 메뉴, 머리글(빠른 검색·업무 소속 선택), 작업 탭
├─ pages/              화면 단위 (11개: main, my-work, issues, documents …)
├─ features/           업무 단위 (8개: issue, documents, knowledge, operations,
│  └─ <업무>/            retrieval, feedback, session, work-tabs)
│     ├─ api/          서버 호출과 요청·응답 타입
│     ├─ model/        쿼리 키, useQuery 훅, 상태 문구·색 같은 화면 규칙
│     └─ components/   그 업무에서만 쓰는 대화상자·패널
└─ common/
   ├─ api/             apiRequest(fetch 래퍼), ApiError, 오류 문구, 커서 페이지
   ├─ components/      Button · Dialog · Feedback(Chip·Notice·Empty·Loading) · Fields · Table · Tabs · Brand
   └─ styles/          tokens.css(디자인 토큰) · base.css · components.css
```

의존 방향은 `app → pages → features → common` 한 방향입니다.

- `common`은 `features`·`pages`를 import하지 않습니다(코드에서 0건 확인).
- `features`는 `pages`를 import하지 않습니다(0건).
- 업무끼리는 `session`(현재 세션·쿼리 키 기준)과 `work-tabs`(열린 탭)만 공유합니다.
- 화면은 `pages`에서 조립하고, 서버 호출과 데이터 규칙은 `features`에 둡니다. 큰 화면(이슈 업무 공간, 지식 승인, 운영 관리)도 페이지 파일은 조립만 하고 대화상자는 `features/*/components`로 뺐습니다.
- 첫 화면에 필요 없는 페이지(이슈·문서함·질의·지식·부서 지식함·운영)는 `React.lazy`로 나눠 불러옵니다.

## 3. 설계 원칙

### 3.1 화면은 권한을 판단하지 않는다

권한 판단은 Spring Core 한 곳에서만 합니다. 화면은 서버가 준 결과만 그립니다.

- 버튼 노출은 서버가 계산해 준 값(`canTriage`, `canDecide`, `canReadRaw`, `canLink`, `canDraftKnowledge`, 업무별 `capabilities`)을 따릅니다. 버튼을 숨기는 것은 편의일 뿐이고, 서버는 요청마다 다시 검사합니다.
- 서버가 빼고 준 목록을 화면에서 다시 거르지 않습니다.
- 읽을 수 없는 자료는 흔적을 남기지 않습니다. 제목·건수·잠금 표시를 만들지 않고, 404는 "찾을 수 없음"으로만 보여 줍니다.

### 3.2 서버 데이터와 화면 상태를 나눈다

| 종류 | 도구 | 예 |
|---|---|---|
| 서버 데이터 | TanStack Query | 이슈 목록·상세, 문서, 지식 결재, 운영 현황 |
| 여러 화면이 같이 쓰는 화면 상태 | Zustand | 작업 탭(열기·닫기·비우기) |
| 입력 | React Hook Form + Zod | VOC 접수, 결정 기록, 문서 지식 초안 |
| 위치·선택 | React Router(URL) | `/issues/:id`, `/query?q=`, `/documents?document=` |
| 한 컴포넌트 안의 잠깐 쓰는 값 | useState | 열린 대화상자, 진행 중 표시 |

전역 상태 저장소에 서버 데이터를 복사해 두지 않습니다.

### 3.3 캐시는 업무 소속 단위로 묶는다

모든 업무 쿼리 키는 `workspaceKey(session)` = `['workspace', 조직, 계정, 업무 소속, contextRevision]`으로 시작합니다.

- 업무 소속을 바꾸거나 다시 로그인하면 이 접두사 아래 캐시, 진행 중인 요청, mutation 캐시, 작업 탭을 한 번에 비웁니다(`replaceSession`).
- 서버가 401이나 `ASSIGNMENT_REQUIRED`·`ASSIGNMENT_CHANGED`를 돌려주면 `apiRequest`가 재확인 이벤트를 보내고, 세션이 바뀌었으면 같은 방식으로 비웁니다(`recheckSession`).
- `AppLayout`은 `계정:소속:revision`을 key로 써서 소속이 바뀌면 화면 트리를 새로 만듭니다. 이전 소속의 화면이 남아 다시 열리는 일을 막기 위해서입니다.

### 3.4 명령은 한 번만 반영되게 보낸다

- 등록·결정·상신 같은 명령에는 `Idempotency-Key`를 붙입니다. 키는 입력 내용이 같으면 재사용하고 내용이 바뀌면 새로 만듭니다(`crypto.randomUUID()`). 응답을 못 받고 다시 눌러도 한 번만 처리됩니다.
- 수정 명령에는 `expected_version`(행 버전)을 보냅니다. 다른 사람이 먼저 바꿨으면 409가 오고 "다른 변경이 먼저 반영되었습니다. 새로 조회해 주세요."를 보여 줍니다.
- 처리 중인 버튼은 `busy` 상태로 막고 "처리 중…"을 표시합니다.

### 3.5 실패는 원인별로 다르게 안내한다

서버 오류는 `application/problem+json`의 `code`로 받아 `ApiError(status, code)`로 바꾸고, 문구는 `apiErrorMessage()` 한 곳에서 정합니다.

| 응답 | 화면 문구 |
|---|---|
| 연결 실패 | 서버에 연결할 수 없습니다. 연결을 확인하고 다시 시도해 주세요. |
| 401 | 로그인이 필요합니다. 다시 로그인해 주세요. |
| 403 | 이 작업을 수행할 권한이 없습니다. |
| 409 | 다른 변경이 먼저 반영되었습니다. 새로 조회해 주세요. |
| 413 | 파일 크기는 10 MiB 이하여야 합니다. |
| `LOGIN_LOCKED` | 로그인 실패가 반복되어 잠시 잠겼습니다. 몇 분 뒤 다시 시도해 주세요. |
| `ASSIGNMENT_CHANGED` | 업무 소속이 바뀌었습니다. 해당 소속에서 다시 시도해 주세요. |

질의 화면은 "근거 없음", 권한 변경(`ACL_CHANGED`), 모델 장애를 서로 다르게 보여 줍니다.

### 3.6 실시간 연결 대신 필요한 곳만 다시 조회한다

웹소켓·SSE는 쓰지 않습니다. 처리 중인 상태가 있을 때만 다시 조회합니다.

- 이슈 상세: 정제 중이거나 협업 업무가 남아 있을 때 5초마다, 아니면 멈춤
- 이슈 목록·협업 요청: 15초마다
- 세션: 창으로 돌아올 때마다 확인
- AI 답변은 스트리밍하지 않고 완성된 응답만 보여 줍니다(출력 검사를 통과한 결과만 보여 주기 위해).

## 4. 컴포넌트 모듈

화면은 컴포넌트를 세 층으로 나눠 조립합니다. 아래 층은 위 층을 모르고, 위 층은 아래 층의 prop만 씁니다.

```
pages/                         화면 조립 (16개 파일)
  └─ 데이터 훅 호출, 업무 컴포넌트 배치, 라우트 파라미터 처리
features/<업무>/components/    업무 컴포넌트 (23개 파일)
  └─ 대화상자·패널·목록. 업무 API와 Zod 스키마를 알고, 생김새는 공통 컴포넌트에 맡김
common/components/             공통 컴포넌트 (7개 파일, 16개 컴포넌트)
  └─ 업무를 모름. 생김새(디자인 토큰·클래스)와 접근성(역할·초점·aria)을 책임짐
```

### 4.1 공통 컴포넌트 목록

| 파일 | 컴포넌트 | 주요 prop | 맡는 일 | 쓰는 곳 |
|---|---|---|---|---|
| `Button.tsx` | `Button` | `variant` · `size` · `busy` · `busyLabel` | 종류별 클래스 조립, 기본 `type="button"`, `busy`면 비활성 + `aria-busy` + "처리 중…" | 146곳 · 34개 파일 |
| `Fields.tsx` | `FormField` | `id` · `label` · `required` · `hint` · `error` · `children(control)` | label·필수 표시·도움말·오류를 `aria-describedby`·`aria-invalid`로 연결, 오류는 `role="alert"` | 54곳 · 17개 파일 |
| | `TextInput` · `Textarea` · `Select` · `Checkbox` | 기본 HTML 속성 그대로 | `aria-invalid`면 오류 테두리(`is-error`) | 54곳 · 17개 파일 |
| `Feedback.tsx` | `Chip` · `Badge` | `tone` | 상태 표시. 색만으로 전달하지 않고 글자를 항상 넣음 | 83곳 · 19개 파일 |
| | `Notice` | `tone` · `title` · `announce` · `action` | 성공·경고·위험 안내. `announce`면 `role="status"`, 위험은 `role="alert"` | 91곳 · 34개 파일 |
| | `EmptyState` · `LoadingState` | `title` · `description` · `action` / `label` | 빈 화면은 이유와 다음 행동, 불러오는 중은 스켈레톤 + `role="status"` | 55곳 · 22개 파일 |
| `Dialog.tsx` | `Dialog` | `open` · `title` · `onClose` · `badge` | 기본 `<dialog>`의 `showModal()`. Esc로 닫히고, 닫히면 연 버튼으로 초점을 되돌림 | 20곳 · 18개 파일 |
| `Tabs.tsx` | `Tabs` | `label` · `tabs` · `selected` · `onSelect` | `tablist`·`tab`·`tabpanel` 역할, 좌우 화살표·Home·End로 이동 | 2곳 |
| `Table.tsx` | `Table<Row>` | `rows` · `columns` · `rowKey` · `selected` | 숨은 caption으로 표 이름. 760px 아래에서는 행이 카드로 바뀜 | 1곳 |
| `Brand.tsx` | `Brand` | 없음 | 왼쪽 메뉴의 로고와 "내부 AI" 표시 | 1곳 |

쓰는 곳은 `common/components` 밖에서 JSX로 쓴 횟수를 셌습니다. 화면 코드에 `<dialog>`를 직접 쓴 곳은 0곳입니다.

### 4.2 공통 컴포넌트를 만든 방식

- **업무를 모른다.** `common/components`는 `features`·`pages`를 import하지 않습니다. 이슈·문서·지식 같은 업무 이름이 들어가지 않습니다.
- **기본 HTML 속성을 그대로 받는다.** `TextInput`은 `InputHTMLAttributes<HTMLInputElement>`를 그대로 받아 넘기므로 React Hook Form의 `register()` 결과를 바로 펼쳐 넣을 수 있습니다.
- **연결은 컴포넌트가, 입력 요소는 화면이 고른다.** `FormField`는 `children`을 함수로 받아 `id`·`aria-invalid`·`aria-describedby`를 넘겨 줍니다. 화면은 받은 값을 `TextInput`·`Textarea`·`Select` 중 맞는 것에 펼치기만 하면 되고, label과 오류 문구의 연결을 빠뜨릴 수 없습니다.
- **종류는 문자열 유니온으로 막는다.** `ButtonVariant`, `ChipTone`이 유니온 타입이라 없는 종류를 쓰면 타입 검사에서 실패합니다.
- **표는 행 타입을 받는다.** `Table<Row>`는 행 타입을 제네릭으로 받아 `columns[].cell(row)`에서 행 필드를 타입 검사합니다.

### 4.3 업무 컴포넌트에서 조립하는 예

VOC 접수 대화상자(`features/issue/components/IssueIntakeDialog.tsx`)는 공통 컴포넌트만으로 화면을 만들고, 자기는 검증 규칙과 서버 호출만 가집니다.

```tsx
const schema = z.object({
  title: z.string().trim().min(1, '제목을 입력해 주세요.').max(255),
  product: z.string().trim().min(1, '제품 또는 서비스 코드를 입력해 주세요.').max(120),
  /* … */
})

return <Dialog open title="새 VOC 접수" onClose={() => { if (!isSubmitting) onClose() }}>
  <form noValidate className="form-stack" onSubmit={handleSubmit(submit)}>
    <FormField id="voice-title" label="제목" required error={errors.title?.message}>
      {(props) => <TextInput {...props} {...register('title')} maxLength={255} required />}
    </FormField>
    {/* 제품·접수 부서·접수 시각·원문도 같은 방식 */}
    {errors.root?.message && <Notice tone="danger" announce>{errors.root.message}</Notice>}
    <div className="form-actions">
      <Button disabled={isSubmitting} onClick={onClose}>취소</Button>
      <Button type="submit" variant="primary" busy={isSubmitting} busyLabel="접수 중">접수</Button>
    </div>
  </form>
</Dialog>
```

- 초점 이동과 Esc 처리는 `Dialog`가, 오류 문구 연결은 `FormField`가, 처리 중 표시는 `Button`이 맡습니다.
- 대화상자 파일은 접수 폼 하나만 다룹니다. 이슈 업무 공간 같은 큰 화면은 이런 대화상자를 여러 개 열고 닫는 조립만 합니다.

### 4.4 아직 공통 컴포넌트로 옮기지 않은 곳

| 직접 쓴 마크업 | 곳 | 옮길 곳 |
|---|---|---|
| 목록 행 버튼(`master-row`), 폴더 버튼(`folder-btn`) | 이슈 목록, 부서 지식함, 지식 업무 공간, 문서함 폴더 트리 | `ListRow` 컴포넌트(선택 상태·`aria-current` 포함) |
| 보기 전환 버튼(`seg-btn`) | 로그인, 이슈 목록, 지식 업무 공간, 부서 지식함, 내 업무 | `SegmentedControl` 컴포넌트 |
| `btn` 클래스를 직접 붙인 `<button>` 8곳, `<Link>` 9곳 | 질의 화면, 메인, 내 업무, 지식 업무 공간, 문서 목록 | `Button`, 링크 모양은 `buttonClass()` |
| 체크박스 `<input type="checkbox">` 8곳 | 배포 대상 표, 권한 규칙, 협업 요청, 이슈 종결 | 이미 있는 `Checkbox`(현재 0곳) |
| 질문·검색 입력 4곳, `<select>` 10곳 | 메인·내 업무·질의 화면의 AI 질문 칸, 머리글 빠른 검색, 이슈 목록·업무 공간 필터 | `TextInput` · `Select` |

생김새는 모두 같은 토큰·클래스를 쓰므로 화면은 같게 보입니다. 다만 prop으로 종류를 고르는 규칙(6.2)에서 벗어나므로 위 순서대로 옮길 예정입니다.

## 5. 코드 스타일

| 항목 | 규칙 |
|---|---|
| TypeScript | `strict`, `noUnusedLocals`, `noUnusedParameters`, `verbatimModuleSyntax`(타입은 `import type`). `any`는 쓰지 않음(0건) |
| export | 이름 있는 export만 씀(default export 0건) |
| 서식 | 세미콜론 없음, 작은따옴표, 2칸 들여쓰기 |
| 파일 이름 | 컴포넌트 `PascalCase.tsx`, API `xxxApi.ts`, 모델 `xxx.ts` |
| API 모듈 | `export const issueApi = { list, detail, triage, … }` 객체 하나. 함수마다 요청·응답 타입을 붙이고 `AbortSignal`을 받음 |
| 필드 이름 | 요청 본문은 서버 계약대로 snake_case(`expected_version`), 응답 타입은 서버가 주는 모양 그대로 |
| 상태 이름 | 서버 상태값은 문자열 유니온 타입(`IssueState`), 화면 문구·색은 `Record<상태, [문구, 색]>` 표 하나에서 정함 |
| 쿼리 훅 | `useIssueQueue`, `useIssueDetail`처럼 `use` + 업무 + 대상. 쿼리 키는 업무별 키 함수(`issueKey(session)`)에서 이어 붙임 |
| 주석 | 왜 그렇게 했는지만 짧게 씀. 파일 맨 위에 작업 번호(`[S002]` 등) 개발 내역 |
| 인라인 스타일 | 거의 쓰지 않음(7곳, 스켈레톤 줄 너비 같은 값만) |

## 6. 스타일 가이드

### 6.1 디자인 토큰

색 값은 `tokens.css`에만 둡니다. `components.css`·`base.css`에는 16진 색 값이 하나도 없고 모두 `var(--…)`로 씁니다(약 620곳).

| 묶음 | 토큰 | 쓰임 |
|---|---|---|
| 왼쪽 메뉴 | `--color-rail-*` (#111827 바탕) | 어두운 슬레이트 메뉴 |
| 작업 영역 | `--color-canvas` #f4f6f9, `--color-surface` #fff | 바탕과 카드 |
| 글자 | `--color-ink` #0f172a → `secondary` → `muted` #475569 | 흰 바탕 대비 4.5:1 이상 |
| 주 동작 | `--color-primary` #2b3e9e | 한 화면에 주 버튼 하나 |
| AI 전용 | `--color-ai-*` 보라 | AI 제안·초안·내부 AI 표시에만 사용 |
| 상태 | success · warning · danger · neutral | 항상 글자와 함께 씀 |
| 분류 | scope(범위) · security(등급) · link(중복·관련·선행·원인) | 칩 색을 서로 섞지 않음 |
| 글자 크기 | 12 · 13 · 14(본문) · 15 · 17 · 20 · 24 · 28px | 본문 14px 이상 |
| 간격 | 4 · 8 · 12 · 16 · 20 · 24 · 32px | 4px 단위 |
| 모서리 | 컨트롤 8px, 카드 12px | |
| 크기 | 컨트롤 높이 40px, 머리글 52px, 메뉴 216px | 클릭 영역 40px 이상 |
| 글꼴 | Pretendard → Noto Sans KR → 맑은 고딕(로컬) | 외부 폰트·CDN 없음 |

### 6.2 클래스 이름

CSS Modules·Tailwind 없이 전역 CSS 한 벌을 씁니다. 이름은 BEM 형태입니다.

- 블록·요소·변형: `.btn`, `.btn--primary`, `.btn--sm`, `.empty-state__title`, `.chip--ai`
- 상태: `.is-active`, `.is-selected`, `.is-error`
- 컴포넌트는 클래스를 직접 조립하지 않고 공통 컴포넌트의 prop(`variant`, `tone`, `size`)으로 고릅니다. 아직 직접 붙인 곳은 4.4에 정리했습니다.

### 6.3 버튼과 칩 고르기

공통 컴포넌트의 목록과 역할은 [4장](#4-컴포넌트-모듈)에 있습니다. 여기서는 종류와 색을 고르는 기준만 정합니다.

#### 버튼 고르기

| 종류 | 쓰는 곳 | 현재 사용 |
|---|---|---|
| `primary` | 그 화면·대화상자의 주 동작 하나 (접수, 분류 확정, 상신, 게시) | 33곳 |
| `secondary`(기본값) | 취소, 다시 조회 같은 보조 동작. prop을 생략하면 이 종류 | 기본값 |
| `ghost` | 로그아웃, 패널 닫기, 취소, 기록 열기·닫기 같은 작은 보조 버튼. `size="sm"`과 같이 씀 | 18곳 |
| `danger` | 보관·폐기처럼 되돌리기 어려운 동작 | 5곳 + 조건부 2곳 |
| `danger-solid` | 지식 결재 반려처럼 확정하면 흐름이 끝나는 동작 | 조건부 1곳 |
| `ai` | 내부 AI에 질문을 보내는 버튼 | 1곳(내 업무) |
| `link` | 글자 링크처럼 보이는 이동 동작 (전체 보기, 이슈 열기) | 7곳(`<Link>` 5 · `<button>` 2, 클래스 직접 사용) |

같은 버튼이 상황에 따라 바뀌면 조건으로 고릅니다. 예: `variant={mode === 'archive' ? 'danger' : 'primary'}`.

#### 칩 색 고르기

| tone | 뜻 | 예 |
|---|---|---|
| `neutral` | 진행 전·끝난 상태, 단순 정보 | 정제 중, 종결 |
| `primary` | 지금 처리 중, 내 기본 소속 | 처리 중, 결정됨, 주 소속 |
| `warning` | 사람이 봐야 할 대기 | 분류 대기, 합의 진행 중 |
| `danger` | 실패·격리 | 분석 실패, 격리, 평가 FAIL |
| `success` | 완료·통과 | 합의 완료, 평가 PASS |
| `ai` | AI가 만든 것 표시에만 | AI 제안, AI 초안 · 담당자 검토, 내부 AI · 외부 전송 없음 |
| `security` | 보안 등급·권한 범위 | 문서 등급, 검색 가능 ACL n개 |
| `scope` | 공유 범위 (토큰만 준비, 현재 0곳) | |
| `dup` · `rel` · `pre` · `cause` | 이슈 연결 종류 | 중복, 관련, 선행, 원인 |
| `demo` | 시연용 가상 데이터 표시 | 시연용 가상 VOC |

상태값과 문구·색은 업무 모델 파일의 표 하나에서 정합니다. 화면에서 `if`로 색을 고르지 않습니다.

```ts
const stateLabel: Record<IssueState, [string, ChipTone]> = {
  ANALYZED: ['분류 대기', 'warning'], ANALYSIS_FAILED: ['분석 실패', 'danger'],
  OPEN: ['처리 중', 'primary'], CLOSED: ['종결', 'neutral'], /* … */
}
```

`Record<IssueState, …>`라서 서버 상태가 하나 늘면 표를 채우기 전까지 타입 검사가 실패합니다.

### 6.4 입력과 검증

![입력 오류 화면](dialog-validation.png)

- 입력 폼은 React Hook Form + Zod 스키마로 검증합니다. `<form noValidate>`로 브라우저 기본 말풍선은 끄고, 오류는 칸 바로 아래에 글자로 보여 줍니다.
- 오류 문구는 스키마에 적습니다. 형식은 "○○을 입력해 주세요.", "○○을 확인해 주세요." 두 가지입니다.

```ts
const schema = z.object({
  title: z.string().trim().min(1, '제목을 입력해 주세요.').max(255),
  received: z.string().min(1, '접수 시각을 입력해 주세요.')
    .refine((v) => !Number.isNaN(new Date(v).getTime()), '접수 시각을 확인해 주세요.'),
})
```

- 제출하면 첫 번째 오류 칸으로 초점이 갑니다(React Hook Form 기본 동작). 칸은 `aria-invalid`, 오류 글자는 `aria-describedby`로 연결되어 화면 읽기 도구가 칸과 오류를 같이 읽습니다.
- 서버 오류는 칸이 아니라 폼 전체 오류(`setError('root', …)`)로 받아 `Notice tone="danger" announce`로 보여 줍니다. 문구는 `apiErrorMessage(error, 이 화면에서의 409 문구)`로 만듭니다.
- 제출 중에는 대화상자를 닫지 않습니다(`onClose`에서 `isSubmitting` 확인).
- 같은 입력으로 다시 제출하면 같은 `Idempotency-Key`를 씁니다. 키를 만드는 곳은 14개 파일이고, 그중 대화상자 8곳은 아래처럼 입력 내용과 비교해 키를 다시 씁니다.

```ts
const signature = JSON.stringify(payload)
if (key.current?.values !== signature) key.current = { values: signature, id: crypto.randomUUID() }
await mutation.mutateAsync({ body: payload, key: key.current.id })
```

### 6.5 안내 문구

| 종류 | 규칙 | 예 |
|---|---|---|
| 말투 | 합쇼체, 짧은 한 문장. 할 일은 "~해 주세요" | 업무 소속을 다시 선택해 주세요. |
| 오류 | 무엇이 안 됐는지 + 사용자가 할 일 | 다른 변경이 먼저 반영되었습니다. 새로 조회해 주세요. |
| 빈 화면 | 제목은 무엇이 없는지, 설명은 다음 행동 | 표시할 이슈가 없습니다. / 다른 상태를 고르거나 새 VOC를 접수해 주세요. |
| 결과 알림 | 성공은 `Notice tone="success" announce`, 되돌리기 어려운 동작 앞에는 `warning`으로 결과를 미리 알림 | 문서가 목록과 검색에서 제외됩니다. |
| AI 표시 | AI가 만든 내용은 `ai` 칩으로 출처를 밝히고, 사람이 확정해야 하는 것은 그렇게 적음 | AI 초안 · 담당자 검토 |
| 날짜 | `Intl.DateTimeFormat('ko-KR')` 한 곳(`formatDateTime`)에서 만듦 | 2026. 1. 15. 오후 5:00 |

문구를 고칠 때는 Playwright 시험이 화면 문구로 요소를 찾으므로(`getByText`, `getByRole(name)`) 시험도 같이 고칩니다.

### 6.6 초점과 키보드

- 모든 조작 요소는 `:focus-visible`에서 2px 테두리(`--color-focus`)를 보여 줍니다. 마우스로 누를 때는 보이지 않고 키보드로 이동할 때만 보입니다.
- 대화상자는 기본 `<dialog>`의 `showModal()`을 써서 바깥으로 초점이 나가지 않고, 닫히면 연 버튼으로 초점을 돌립니다. Esc는 `onClose`와 같게 처리합니다.
- 탭은 좌우 화살표·Home·End로 옮기고, 선택된 탭만 `tabIndex=0`입니다.
- 글자로 보이지 않는 이름은 `aria-label`이나 `.sr-only` 글자로 붙입니다(닫기 ×, 로딩 스켈레톤, 그래프).
- 그래프는 `role="img"`와 수치를 담은 `aria-label`을 같이 둡니다. 예: "권한 필터 5ms, 질문 임베딩 81ms, …".

### 6.7 화면 배치

- 기준 해상도 1440×900. 1120px 아래에서는 메뉴 폭을 줄이고 목록·상세처럼 나란히 놓인 칸을 위아래로 쌓습니다. 760px 아래에서는 왼쪽 메뉴가 위쪽 가로 메뉴로 바뀌고 머리글이 줄바꿈됩니다.
- 1440·1024·390px 너비에서 가로 스크롤이 생기지 않는지 시험으로 확인합니다.
- 목록에서 이슈를 누르면 메뉴를 옮기지 않고 오른쪽 넓은 패널에서 처리합니다. 단계별 주 버튼은 위쪽 오른쪽에 둡니다.
- 비활성 버튼은 이유를 버튼 옆 글자로 보여 줍니다(마우스를 올려야 보이는 방식은 쓰지 않음).
- 요구사항에 없는 통계 카드, 그라데이션·장식 카드는 넣지 않습니다.

## 7. 시험

| 종류 | 파일 | 내용 |
|---|---|---|
| 단위 | `features/work-tabs/model/workTabs.test.ts` | 작업 탭 열기·중복·닫기 |
| 화면 흐름(Core 모의) | `e2e/web.spec.ts` 6개 | 로그인·업무 소속 선택, 문서 등록·게시·지식 초안·질의, VOC 반입부터 종결까지, 소속 회수·세션 만료, 운영 관리 재처리·평가 관문, 검색 검증 그래프. 모든 쓰기 요청에 CSRF 헤더가 붙는지도 검사 |
| 접근성 | `web.spec.ts` + axe | WCAG 2A·2AA·2.1AA 위반 0건 |
| 실제 연결 | `e2e/live.spec.ts` 12개 등 | 실제 Core·AI 서비스·로컬 LLM과 대표 흐름, 평가 관문, 멀티홉 질의 |
| 부하 | `e2e/load.spec.ts` | 동시 질문 1·4·8건 응답 시간 |

## 8. 새 화면을 추가할 때 확인할 것

1. 서버 호출은 `features/<업무>/api`에 `xxxApi` 객체로, 쿼리 훅은 `model`에 둔다. 쿼리 키는 `workspaceKey(session)`에서 시작한다.
2. 버튼 노출은 서버가 준 `can…`·`capabilities` 값을 따른다. 화면에서 권한을 계산하지 않는다.
3. 쓰기 명령에는 `Idempotency-Key`, 수정에는 `expected_version`을 보낸다.
4. 오류 문구는 `apiErrorMessage()`에 추가하고 화면에서 따로 만들지 않는다.
5. 색은 토큰만 쓰고, 상태는 글자와 함께 보여 준다.
6. 대화상자·탭·입력은 공통 컴포넌트를 쓴다. 버튼 종류와 칩 색은 6.3 표를 따르고, 상태 문구·색은 모델 파일의 `Record` 표에 둔다.
7. 입력 검증은 Zod 스키마에 문구까지 적고, 서버 오류는 폼 전체 오류로 보여 준다.
8. Playwright 흐름 시험과 axe 검사를 추가하고, 1440·1024·390px 가로 스크롤을 확인한다.

## 9. 처음 계획과 다르게 간 부분

개발 지침(web/PROMPT.md)과 현재 코드가 다른 곳입니다.

| 처음 계획 | 현재 |
|---|---|
| API 클라이언트를 OpenAPI에서 생성 | 업무별 `xxxApi` 객체를 직접 작성하고 타입을 붙임. OpenAPI 계약 파일은 Core–AI 구간(`contracts/core-ai.openapi.json`)에만 있음 |
| CSS Modules 또는 Tailwind | 디자인 토큰 + 전역 BEM CSS 한 벌 |
| Storybook 또는 컴포넌트 시험 | 컴포넌트는 Playwright 화면 흐름 시험 안에서 확인 |
