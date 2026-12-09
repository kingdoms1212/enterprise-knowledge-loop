// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S059] 2026-12-09 동시 질문 부하 측정(병목 튜닝 전후 비교)
import { expect, test } from '@playwright/test'
import type { Browser, Page } from '@playwright/test'

/**
 * Concurrent question load against the local stack (same switches as eval-gate.spec.ts). Five department members ask
 * questions from the demo evaluation corpus at the same time, at several concurrency levels, and the test prints the
 * client latency (p50, p95, max) and the status counts of each level. It asserts only that nothing is lost: every
 * question gets an answer or a defined busy/timeout status. Use it to compare settings, not as a pass/fail gate.
 */
const base = process.env.EKL_LIVE_URL
const password = process.env.EKL_LIVE_PASSWORD ?? ''
const levels = (process.env.EKL_LOAD_LEVELS ?? '1,4,8').split(',').map(Number)
const organization = '90000000-0000-0000-0000-000000000001'
const members = [
  { employee: '00101', department: '고객지원팀', question: '고객 문의는 어떻게 분류하나요?' },
  { employee: '00102', department: '개발팀', question: '코드 리뷰 규칙이 어떻게 되나요?' },
  { employee: '00103', department: '인사팀', question: '연차 휴가는 어떻게 신청하나요?' },
  { employee: '00104', department: '운영팀', question: '장애 보고서에는 무엇을 적어야 하나요?' },
  { employee: '00105', department: '영업팀', question: '영업 방문 기록은 어떻게 남기나요?' },
]

test.skip(!base || !password, 'EKL_LIVE_URL and EKL_LIVE_PASSWORD are required')
test.setTimeout(900_000)

async function signIn(browser: Browser, employee: string, department: string) {
  const context = await browser.newContext({ baseURL: base, ignoreHTTPSErrors: true })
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

/** One question from the signed-in page; returns the status the user would see and the client latency. */
async function ask(page: Page, question: string) {
  return page.evaluate(async (question) => {
    const csrf = await (await fetch('/api/v1/authentication/csrf', { credentials: 'same-origin' })).json()
    const started = performance.now()
    const response = await fetch('/api/v1/rag/queries', { method: 'POST', credentials: 'same-origin',
      headers: { Accept: 'application/json', 'Content-Type': 'application/json', [csrf.headerName]: csrf.token,
        'Idempotency-Key': crypto.randomUUID() },
      body: JSON.stringify({ question, top_k: 5 }) })
    const text = await response.text()
    let status = String(response.status)
    try { status = response.ok ? JSON.parse(text).status : status + ':' + (JSON.parse(text).code ?? '') } catch { /* keep */ }
    return { status, ms: Math.round(performance.now() - started) }
  }, question)
}

const percentile = (values: number[], p: number) => [...values].sort((a, b) => a - b)[Math.min(values.length - 1,
  Math.ceil(values.length * p) - 1)]

test('동시 질문 부하: 수준별 응답 시간과 상태', async ({ browser }) => {
  const pages = await Promise.all(members.map((member) => signIn(browser, member.employee, member.department)))
  await ask(pages[0], members[0].question)   // warm up the models once
  for (const level of levels) {
    const runs = Array.from({ length: level }, (_, i) => ask(pages[i % pages.length], members[i % members.length].question))
    const started = Date.now()
    const results = await Promise.all(runs)
    const wall = Date.now() - started
    const ms = results.map((result) => result.ms)
    const statuses = results.reduce<Record<string, number>>((all, result) => ({ ...all, [result.status]: (all[result.status] ?? 0) + 1 }), {})
    console.log(`load level=${level} wall=${wall}ms p50=${percentile(ms, 0.5)}ms p95=${percentile(ms, 0.95)}ms `
      + `max=${Math.max(...ms)}ms statuses=${JSON.stringify(statuses)}`)
    expect(results.every((result) => /^(ANSWERED|NO_EVIDENCE|TIMEOUT|AI_UNAVAILABLE|503:.*)$/.test(result.status)),
      JSON.stringify(statuses)).toBe(true)
  }
})
