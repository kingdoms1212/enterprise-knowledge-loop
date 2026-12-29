// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S080] 2026-12-30 근거 경로 화면 표시: 질의 화면의 근거 자료와 검색 추적 화면의 그래프 후보
import { expect, test } from '@playwright/test'
import type { Browser } from '@playwright/test'

/**
 * Live check against the local stack with the multi-hop v2 corpus published (graph on). The operations member asks a
 * question whose fix document is found only through the knowledge graph; the answer's evidence list and the trace show
 * the path that tied it to the question.
 */
const base = process.env.EKL_LIVE_URL
const password = process.env.EKL_LIVE_PASSWORD ?? ''
const shots = process.env.EKL_SHOTS
const organization = '90000000-0000-0000-0000-000000000001'

test.skip(!base || !password, 'EKL_LIVE_URL and EKL_LIVE_PASSWORD are required')
test.setTimeout(300_000)

async function signIn(browser: Browser, employee: string, department: string) {
  const context = await browser.newContext({ baseURL: base, ignoreHTTPSErrors: true, viewport: { width: 1440, height: 900 },
    deviceScaleFactor: shots ? 2 : 1 })
  const page = await context.newPage()
  await page.goto('/login')
  await page.getByLabel('조직 ID').fill(organization)
  await page.getByRole('textbox', { name: /^사번/ }).fill(employee)
  await page.getByLabel('비밀번호').fill(password)
  await page.getByRole('button', { name: '로그인', exact: true }).click()
  const home = page.getByRole('heading', { name: '업무 현황', level: 1 })
  const choose = page.getByRole('heading', { name: '업무 소속 선택' })
  await expect(home.or(choose)).toBeVisible()
  if (await choose.isVisible()) {
    await page.getByRole('radio', { name: new RegExp(department) }).check()
    await page.getByRole('button', { name: '이 소속으로 시작' }).click()
  }
  await expect(home).toBeVisible()
  return page
}

test('그래프로 찾은 근거에 연결 경로가 보인다', async ({ browser }) => {
  const page = await signIn(browser, '00104', '운영팀')
  await page.goto('/query?q=' + encodeURIComponent('고객 알림 메일이 늦게 도착하면 어떻게 해야 하나요?'))
  await expect(page.getByText(/근거 \d+건 확인됨/)).toBeVisible({ timeout: 120_000 })
  const path = page.getByText(/^연결: '/).first()
  await expect(path).toBeVisible()
  if (shots) {
    await path.scrollIntoViewIfNeeded()
    await page.screenshot({ path: shots + '/evidence-path-answer.png', fullPage: true })
  }
  await page.getByRole('link', { name: '운영 관리' }).first().click()
  await page.getByRole('tab', { name: '검색 검증(추적)' }).click()
  await page.getByRole('button', { name: '추적', exact: true }).first().click()
  const traced = page.getByText(/· 연결: '/).first()
  await expect(traced).toBeVisible()
  if (shots) {
    await traced.evaluate((node) => node.scrollIntoView({ block: 'center' }))
    await page.screenshot({ path: shots + '/evidence-path-trace.png' })
  }
})
