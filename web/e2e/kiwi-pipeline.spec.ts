// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S063] 2026-12-10 Kiwi 형태소 키워드 색인 파이프라인 비교
import { readFileSync } from 'node:fs'
import { expect, test } from '@playwright/test'
import type { Browser, Page } from '@playwright/test'

/**
 * Live comparison of the Kiwi keyword pipeline (demo-v3-kiwi) with the active pipeline, on the local stack (same
 * switches as eval-gate.spec.ts; the HOLDOUT and multi-hop corpora are already published). It builds the Kiwi
 * candidate index next to the active one and runs the same sets on both. It does not activate anything.
 */
const base = process.env.EKL_LIVE_URL
const password = process.env.EKL_LIVE_PASSWORD ?? ''
const organization = '90000000-0000-0000-0000-000000000001'
const kiwiPipeline = '90000000-0000-0000-0000-0000000000a5'
const shots = process.env.EKL_SHOTS
type Fixture = { set: { task: string; split: string; version: number; items: unknown[] } }
const load = (name: string) => JSON.parse(readFileSync(new URL('../../docs/eval/' + name, import.meta.url), 'utf-8')) as Fixture

test.skip(!base || !password, 'EKL_LIVE_URL and EKL_LIVE_PASSWORD are required')
test.setTimeout(1_800_000)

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

/** A JSON call from the signed-in page, with the CSRF header the Web client would send. */
async function api(page: Page, method: string, path: string, body?: unknown) {
  return page.evaluate(async ({ method, path, body }) => {
    const headers: Record<string, string> = { Accept: 'application/json' }
    if (method !== 'GET') {
      const csrf = await (await fetch('/api/v1/authentication/csrf', { credentials: 'same-origin' })).json()
      headers[csrf.headerName] = csrf.token
      headers['Content-Type'] = 'application/json'
      headers['Idempotency-Key'] = crypto.randomUUID()
    }
    const response = await fetch('/api/v1' + path, { method, headers, credentials: 'same-origin',
      body: body === undefined ? undefined : JSON.stringify(body) })
    return { status: response.status, body: await response.text() }
  }, { method, path, body })
}

const rail = (page: Page) => page.getByRole('complementary', { name: '주 메뉴' })

test('Kiwi 후보 색인을 만들고 활성 구성과 같은 묶음으로 비교', async ({ browser }) => {
  const page = await signIn(browser, '00104', '운영팀')
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await page.getByRole('tab', { name: '파이프라인·평가 관문' }).click()
  await page.getByLabel('구성 버전').selectOption(kiwiPipeline)
  if (!(await page.getByText(/평가 준비 완료/).count())) {
    await page.getByRole('button', { name: '후보 색인 만들기' }).click()
    await expect(page.getByText(/후보 색인 작업을 요청했습니다/)).toBeVisible()
  }
  await expect(async () => {
    await page.getByRole('button', { name: '다시 조회' }).click()
    await expect(page.getByText(/평가 준비 완료/)).toBeVisible({ timeout: 3_000 })
  }).toPass({ timeout: 1_200_000, intervals: [15_000] })
  const listed = JSON.parse((await api(page, 'GET', '/pipelines')).body) as {
    active: string; sets: { id: string; task: string; split: string; version: number }[] }
  const active = listed.active
  for (const name of ['demo-holdout-v1.json', 'demo-multihop-v1.json']) {
    // The set may already be stored (loaded by an earlier run); the stored one is used as it is.
    const wanted = load(name).set
    const stored = listed.sets.find((s) => s.task === wanted.task && s.split === wanted.split && s.version === wanted.version)
    let set = stored?.id
    if (!set) {
      const loaded = await api(page, 'POST', '/eval-sets', wanted)
      expect(loaded.status, loaded.body).toBe(200)
      set = JSON.parse(loaded.body).eval_set_id as string
    }
    for (const [label, pipeline] of [['active', active], ['kiwi', kiwiPipeline]]) {
      const run = await api(page, 'POST', '/pipelines/' + pipeline + '/eval-runs', { eval_set_id: set })
      expect(run.status, run.body).toBe(200)
      console.log(name + ' ' + label + ': ' + run.body)
    }
  }
  await page.context().close()
})
