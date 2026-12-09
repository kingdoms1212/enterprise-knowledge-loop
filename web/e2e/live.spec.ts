// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S030] 2026-11-29 실제 Core 연동 점검에서 찾은 화면 문제 수정
// [S038] 2026-11-30 추가 배포 공유 범위 안내와 실제 연동 점검 확장
// [S051] 2026-12-09 검색 검증(추적) 화면
import { expect, test } from '@playwright/test'
import type { Browser, Page } from '@playwright/test'

/**
 * Live check against a running Core, AI service and Vite dev server with the demo organization (EKL_DEMO_ENABLED).
 * Skipped unless EKL_LIVE_URL (for example https://localhost:5173) and EKL_LIVE_PASSWORD are set. It never mocks Core:
 * every response shape comes from the real API. Each step fails on an unexpected 4xx/5xx or a console error.
 */
const base = process.env.EKL_LIVE_URL
const password = process.env.EKL_LIVE_PASSWORD ?? ''
const shots = process.env.EKL_SHOTS
const organization = '90000000-0000-0000-0000-000000000001'
const stamp = Date.now().toString(36)
// 화면 캡처 때는 빈 점검 DB에서 돌리므로 구분값을 화면에 붙이지 않는다
const tag = shots ? '' : ' ' + stamp

test.skip(!base || !password, 'EKL_LIVE_URL and EKL_LIVE_PASSWORD are required')
test.describe.configure({ mode: 'serial' })
test.setTimeout(240_000)

type Watch = { failures: string[] }

function watch(page: Page, allowed: RegExp[] = []): Watch {
  const result: Watch = { failures: [] }
  page.on('response', (response) => {
    const url = new URL(response.url())
    if (!url.pathname.startsWith('/api/v1') || response.status() < 400) return
    const line = response.request().method() + ' ' + url.pathname + ' → ' + response.status()
    if (!allowed.some((pattern) => pattern.test(line))) result.failures.push(line)
  })
  page.on('console', (message) => {
    if (message.type() === 'error' && !/Failed to load resource/.test(message.text())) result.failures.push('console: ' + message.text())
  })
  page.on('pageerror', (error) => result.failures.push('pageerror: ' + error.message))
  return result
}

async function shot(page: Page, name: string) {
  if (shots) await page.screenshot({ path: shots + '/live-' + name + '.png', fullPage: true })
}

async function signIn(browser: Browser, employee: string, department: RegExp) {
  const context = await browser.newContext({ baseURL: base, ignoreHTTPSErrors: true, viewport: { width: 1440, height: 900 }, deviceScaleFactor: shots ? 2 : 1 })
  const page = await context.newPage()
  const seen = watch(page, [/GET \/api\/v1\/me → 401/, /GET \/api\/v1\/operations\/capabilities → 40[34]/])
  await page.goto('/login')
  await page.getByLabel('조직 ID').fill(organization)
  await page.getByRole('textbox', { name: /^사번/ }).fill(employee)
  await page.getByLabel('비밀번호').fill(password)
  await page.getByRole('button', { name: '로그인', exact: true }).click()
  const home = page.getByRole('heading', { name: '업무 현황', level: 1 })
  const choose = page.getByRole('heading', { name: '업무 소속 선택' })
  await expect(home.or(choose)).toBeVisible()
  if (await choose.isVisible()) {
    await page.getByRole('radio', { name: department }).check()
    await page.getByRole('button', { name: '이 소속으로 시작' }).click()
  }
  await expect(home).toBeVisible()
  await expect(page.getByLabel('업무 소속 선택')).toHaveValue(/./)
  await expect(page.locator('.dept-card__value')).toHaveText(department)
  return { page, seen }
}

const rail = (page: Page) => page.getByRole('complementary', { name: '주 메뉴' })
const issueTitle = '문서 검색이 8초 이상 걸립니다' + tag
let issuePath = ''
const sampleDraft = [
  '## 적용 조건',
  '- 업데이트 이후 오전 시간대 문서 검색이 5초 이상 걸릴 때',
  '- 야간 색인 배치가 업무 시작 시각 이후까지 이어질 때',
  '',
  '## 조치 순서',
  '1. 운영 관리 > 파이프라인에서 야간 색인 작업의 종료 시각을 확인한다.',
  '2. 종료 시각이 09:00 이후면 색인 시작을 02:00으로 앞당긴다.',
  '3. 문서 양이 많으면 개발팀에 문서 유형별 배치 분할을 요청한다.',
  '',
  '## 검증 결과',
  '- 검색 시간이 8초에서 2초로 줄었습니다. (개발팀 협업 회신으로 원인 확인)',
].join('\n')

test('담당자: 접수 → 분류 확정 → 결정 → 협업 요청', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00101', /고객지원팀/)
  await shot(page, '00-main')
  await rail(page).getByRole('link', { name: 'VOC 이슈' }).click()
  await page.getByRole('button', { name: '테스트 접수' }).click()
  const intake = page.getByRole('dialog', { name: '새 VOC 접수' })
  await intake.getByLabel('제목').fill(issueTitle)
  await intake.getByLabel('제품·서비스 코드').fill('DOCS')
  await intake.getByLabel('VOC 원문').fill('업데이트 이후 문서 검색이 8초 이상 걸립니다. 연락처 010-1234-5678로 회신 바랍니다.' + (shots ? '' : ' 접수' + tag))
  await intake.getByRole('button', { name: '접수', exact: true }).click()
  await expect(page).toHaveURL(/\/issues\/[0-9a-f-]{36}$/)
  issuePath = new URL(page.url()).pathname
  await expect(page.getByText('[전화번호]', { exact: false })).toBeVisible({ timeout: 60_000 })
  await expect(page.getByText('010-1234-5678')).toHaveCount(0)
  await shot(page, '03-triage')
  await page.getByRole('button', { name: '분류 확정', exact: true }).click()
  await expect(page.getByRole('heading', { name: issueTitle, level: 1 })).toBeVisible()
  await expect(page.getByRole('tab', { name: '처리' })).toHaveAttribute('aria-selected', 'true')

  await page.getByRole('button', { name: '처리 결정 기록' }).click()
  const decision = page.getByRole('dialog', { name: '사람 결정 기록' })
  await decision.getByLabel('결정 내용').fill('야간 색인 작업 시간을 업무 시간과 분리합니다.')
  await decision.getByLabel('결정 사유').fill('색인 작업과 오전 검색이 겹쳐 지연이 생깁니다.')
  await decision.getByRole('button', { name: '결정 저장' }).click()
  await expect(page.getByText('야간 색인 작업 시간을 업무 시간과 분리합니다.').first()).toBeVisible()

  await page.getByRole('tab', { name: '협업' }).click()
  await page.getByRole('button', { name: '협업 요청', exact: true }).click()
  const task = page.getByRole('dialog', { name: '협업 요청' })
  await task.getByLabel('대상 부서').selectOption({ label: '개발팀' })
  await task.getByLabel('업무 유형').selectOption('REVIEW')
  await task.getByLabel('요청 내용').fill('색인 배치와 검색 지연 원인을 확인해 주세요.' + tag)
  await task.getByRole('button', { name: '요청 보내기' }).click()
  await expect(page.getByText('색인 배치와 검색 지연 원인을 확인해 주세요.' + tag)).toBeVisible()
  await page.getByRole('tab', { name: '처리' }).click()
  await expect(page.getByRole('button', { name: '종결', exact: true })).toBeDisabled()
  await shot(page, '04-in-progress')
  expect(seen.failures).toEqual([])
})

test('관련 부서: 받은 협업 요청 수락 → 진행 → 회신', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00102', /개발팀/)
  await page.goto(issuePath)
  await expect(page.getByRole('heading', { name: issueTitle, level: 1 })).toBeVisible()
  await expect(page.getByText('관련 부서 보기')).toBeVisible()
  await expect(page.getByRole('heading', { name: '종결 영역' })).toHaveCount(0)
  await shot(page, '05-collab-view')
  for (const [command, confirm] of [['수락', '수락 확인'], ['작업 시작', '작업 시작 확인']] as const) {
    await page.getByRole('button', { name: command, exact: true }).first().click()
    await page.getByRole('dialog').getByRole('button', { name: confirm }).click()
    await expect(page.getByRole('dialog')).toHaveCount(0)
  }
  await page.getByRole('button', { name: '완료 회신', exact: true }).first().click()
  const reply = page.getByRole('dialog')
  await reply.getByLabel('회신 내용').fill('야간 색인 배치와 오전 검색 요청이 겹치는 것을 확인했습니다.')
  await reply.getByRole('button', { name: /확인$/ }).click()
  await expect(page.getByText('완료·회신').first()).toBeVisible()
  expect(seen.failures).toEqual([])
})

test('담당자: 처리 결과 기록 → 지식으로 남기기 종결 → 초안 올리기', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00101', /고객지원팀/)
  await page.goto(issuePath)
  await page.getByLabel(/^처리 결과/).fill('검색 시간이 8초에서 2초로 줄었습니다.')
  await page.getByRole('checkbox', { name: '지식으로 남기기' }).check()
  await page.getByRole('button', { name: '종결', exact: true }).click()
  await expect(page.getByRole('heading', { name: '확정된 종결 결과' })).toBeVisible()
  await shot(page, '06-closed')
  await rail(page).getByRole('link', { name: '지식 승인' }).click()
  const draftRow = page.locator('.master-row', { hasText: shots ? issueTitle : stamp })
  await expect(async () => {
    await page.reload()
    await expect(draftRow.first()).toBeVisible({ timeout: 2_000 })
  }).toPass({ timeout: 60_000 })
  await draftRow.first().click()
  await expect(page.getByRole('textbox', { name: /^적용 조건/ })).toBeVisible()
  // 화면 캡처 때만 담당자가 AI 초안을 검토·보완한 모습을 보여 주는 예시 본문으로 바꾼다
  if (shots) {
    await page.getByRole('textbox', { name: /^적용 조건/ }).fill(sampleDraft)
    await page.getByRole('button', { name: '임시 저장', exact: true }).click()
    await expect(page.getByRole('button', { name: '올리기', exact: true })).toBeEnabled()
  }
  await shot(page, '07a-drafter')
  await page.getByRole('button', { name: '올리기', exact: true }).click()
  const submit = page.getByRole('dialog', { name: '지식 올리기' })
  await expect(submit.getByText('개발팀 합의 (협업 완료 부서)')).toBeVisible()
  await submit.getByRole('textbox', { name: /^사유/ }).fill('처리 결과를 공식 지식으로 올립니다.')
  await submit.getByRole('button', { name: '지식 올리기' }).click()
  await expect(page.getByText('올렸습니다.', { exact: false })).toBeVisible()
  expect(seen.failures).toEqual([])
})

async function approve(browser: Browser, employee: string, department: RegExp, label: string, name: string) {
  const { page, seen } = await signIn(browser, employee, department)
  await rail(page).getByRole('link', { name: '지식 승인' }).click()
  await page.getByRole('button', { name: '승인 대기' }).click()
  const row = page.locator('.master-row', { hasText: shots ? issueTitle : stamp })
  await expect(async () => {
    await page.reload()
    await expect(row.first()).toBeVisible({ timeout: 2_000 })
  }).toPass({ timeout: 60_000 })
  await row.first().click()
  await expect(page.getByRole('heading', { name: '원래 이슈 처리 결과' })).toBeVisible()
  await expect(page.getByText('검색 시간이 8초에서 2초로 줄었습니다.').first()).toBeVisible()
  await shot(page, name)
  await page.getByRole('button', { name: label, exact: true }).click()
  await page.getByRole('dialog', { name: label }).getByRole('button', { name: label }).click()
  await expect(page.getByText(/합의 승인을 기록했습니다|게시했습니다/)).toBeVisible()
  expect(seen.failures).toEqual([])
}

test('관련 부서 합의 → 승인자 승인·게시', async ({ browser }) => {
  await approve(browser, '00102', /개발팀/, '합의 승인', '07b-agreement')
  await approve(browser, '00103', /고객지원팀/, '승인하고 게시', '07b-approver')
})

test('부서 지식함: 배포된 지식 열람 확인과 보완 필요', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00101', /고객지원팀/)
  await rail(page).getByRole('link', { name: '부서 지식함' }).click()
  const row = page.locator('.master-row', { hasText: shots ? issueTitle : stamp })
  await expect(async () => {
    await page.reload()
    await expect(row.first()).toBeVisible({ timeout: 2_000 })
  }).toPass({ timeout: 90_000 })
  await row.first().click()
  await expect(page.getByText('검색 시간이 8초에서 2초로 줄었습니다.', { exact: false }).first()).toBeVisible()
  await shot(page, '09-inbox')
  await page.getByRole('button', { name: '보완 필요' }).click()
  await page.getByRole('button', { name: '빠진 내용이 있음' }).click()
  await expect(page.getByText('피드백을 남겼습니다.', { exact: false })).toBeVisible()
  await page.getByRole('button', { name: '열람 확인', exact: true }).click()
  await expect(page.getByText('열람 확인 완료')).toBeVisible()
  expect(seen.failures).toEqual([])
})

test('승인자: 게시 지식 추가 배포는 공유 범위 안에서만', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00103', /고객지원팀/)
  await rail(page).getByRole('link', { name: '부서 지식함' }).click()
  const row = page.locator('.master-row', { hasText: shots ? issueTitle : stamp })
  await expect(async () => {
    await page.reload()
    await expect(row.first()).toBeVisible({ timeout: 2_000 })
  }).toPass({ timeout: 90_000 })
  await row.first().click()
  await page.getByRole('link', { name: '지식 상세' }).click()
  await page.getByRole('button', { name: '추가 배포' }).click()
  const dialog = page.getByRole('dialog', { name: '추가 배포' })
  await dialog.getByRole('checkbox', { name: '운영팀 대상' }).check()
  await expect(dialog.getByText('승인된 공유 범위 밖 부서', { exact: false })).toBeVisible()
  await expect(dialog.getByRole('button', { name: '배포', exact: true })).toBeDisabled()
  await shot(page, '07c-distribution')
  // The demo knowledge is shared within its department only; widening the scope needs a policy approval first.
  await dialog.getByRole('button', { name: '취소' }).click()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(seen.failures).toEqual([])
})

test('문서 등록 → 파싱 → 게시 → 질의 근거와 피드백', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00101', /고객지원팀/)
  await rail(page).getByRole('link', { name: '문서함' }).click()
  await page.getByRole('button', { name: '업로드' }).click()
  const dialog = page.getByRole('dialog', { name: '문서 업로드' })
  await dialog.getByLabel('파일').setInputFiles({ name: 'search-' + stamp + '.txt', mimeType: 'text/plain',
    buffer: Buffer.from('검색 운영 매뉴얼' + tag + '\n\n검색이 느릴 때는 먼저 야간 색인 작업의 종료 시각을 확인합니다.\n\n오전 검색 지연과 겹치면 색인 스케줄을 분리합니다.\n') })
  await dialog.getByLabel('제목').fill('검색 운영 매뉴얼' + tag)
  await dialog.getByRole('button', { name: '등록', exact: true }).click()
  const detail = page.getByRole('complementary', { name: '선택 문서 상세 및 권한 설정' })
  await expect(detail.getByText('검색 운영 매뉴얼' + tag)).toBeVisible()
  await expect(async () => {
    await page.reload()
    await expect(detail.getByText('파싱 완료').first()).toBeVisible({ timeout: 2_000 })
  }).toPass({ timeout: 60_000 })
  await shot(page, '10-documents')
  await detail.getByRole('button', { name: '게시', exact: true }).click()
  await page.getByRole('dialog', { name: '게시', exact: true }).getByRole('button', { name: '게시', exact: true }).click()
  await expect(detail.getByText('게시하고 색인 작업을 요청했습니다.')).toBeVisible()

  await rail(page).getByRole('link', { name: '문서·지식 질의' }).click()
  await page.getByRole('textbox', { name: '문서·지식 질문' }).fill('검색이 느릴 때 색인 작업 종료 시각' + tag)
  await expect(async () => {
    await page.getByRole('button', { name: '질문하기' }).click()
    await expect(page.getByText('근거 자료')).toBeVisible({ timeout: 3_000 })
  }).toPass({ timeout: 60_000 })
  await expect(page.getByRole('link', { name: /검색 운영 매뉴얼/ }).first()).toBeVisible()
  await shot(page, '08-query')
  await page.getByRole('button', { name: '도움됨' }).click()
  await expect(page.getByText('피드백을 남겼습니다.', { exact: false })).toBeVisible()
  expect(seen.failures).toEqual([])
})

test('근거 없는 질문과 내 업무·업무 현황', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00105', /영업팀/)
  await page.goto('/query?q=' + encodeURIComponent('검색이 느릴 때 색인 작업 종료 시각' + tag))
  await expect(page.getByText('확인된 근거가 없습니다.')).toBeVisible()
  await expect(page.getByText('검색 운영 매뉴얼' + tag)).toHaveCount(0)
  await shot(page, '08-no-evidence')
  await rail(page).getByRole('link', { name: '내 업무' }).click()
  await expect(page.getByRole('heading', { name: '내 업무', level: 1 })).toBeVisible()
  await shot(page, '02-work-sales')
  expect(seen.failures).toEqual([])
})

test('운영 관리: 탭과 파이프라인 현황', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00104', /운영팀/)
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await expect(page.getByRole('heading', { name: '운영 관리', level: 1 })).toBeVisible()
  await expect(page.getByRole('tab', { name: '파이프라인·평가 관문' })).toBeVisible()
  await shot(page, '11-operations')
  for (const tab of ['긴급 열람', '볼 수 있는 사람이 없는 자료', '실패 작업 재처리', '배포 현황', '조직 승계']) {
    const target = page.getByRole('tab', { name: tab })
    if (await target.count()) await target.click()
  }
  expect(seen.failures).toEqual([])
})

test('운영 관리: 검색 검증(추적)', async ({ browser }) => {
  const { page, seen } = await signIn(browser, '00104', /운영팀/)
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await page.getByRole('tab', { name: '검색 검증(추적)' }).click()
  const requests = page.getByRole('table', { name: '검색 요청' })
  await expect(requests.getByRole('row').nth(1)).toBeVisible()
  await page.getByLabel('결과').selectOption('ANSWERED')
  await expect(requests.getByRole('row').nth(1)).toContainText('답변')
  await requests.getByRole('row').nth(1).getByRole('button', { name: '추적' }).click()
  await expect(page.getByRole('heading', { name: /^추적 · / })).toBeVisible()
  await expect(page.getByRole('heading', { name: /1\. 검색 후보/ })).toBeVisible()
  await expect(page.getByRole('heading', { name: /4\. 인용/ })).toBeVisible()
  await expect(page.getByText(/검색 가능 ACL \d+개/)).toBeVisible()
  await shot(page, '12-search-trace')
  expect(seen.failures).toEqual([])
})
