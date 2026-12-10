// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG 멀티홉 시연 묶음: 그래프 켬/끔 검색 비교와 검색 검증 화면 캡처
import { readFileSync } from 'node:fs'
import { expect, test } from '@playwright/test'
import type { Browser, Page } from '@playwright/test'

/**
 * Live GraphRAG check against the local stack (same switches as eval-gate.spec.ts). The operations member publishes
 * the multi-hop corpus; the set is run on the active pipeline. Start Core with EKL_RETRIEVAL_GRAPHDEPTH=-1 for the
 * baseline and without it for the graph run, and give each run its label in EKL_GRAPH_LABEL.
 */
const base = process.env.EKL_LIVE_URL
const password = process.env.EKL_LIVE_PASSWORD ?? ''
const shots = process.env.EKL_SHOTS
const label = process.env.EKL_GRAPH_LABEL ?? 'graph'
const organization = '90000000-0000-0000-0000-000000000001'
type Fixture = {
  corpus: { employee: string; department: string; title: string; body: string }[]
  set: { task: string; split: string; version: number; items: { group: string; question: string }[] }
}
const fixture = JSON.parse(readFileSync(new URL('../../docs/eval/demo-multihop-v1.json', import.meta.url), 'utf-8')) as Fixture

test.skip(!base || !password, 'EKL_LIVE_URL and EKL_LIVE_PASSWORD are required')
test.describe.configure({ mode: 'serial' })
test.setTimeout(1_200_000)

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

/**
 * Titles this member has already uploaded, read through every page of the list API. The document page shows only
 * its first page, so checking the screen alone uploaded the corpus again on later runs.
 */
async function uploadedTitles(page: Page) {
  const titles = new Set<string>()
  let cursor: string | null = null
  do {
    const listed = await api(page, 'GET', '/documents?view=UPLOADED_BY_ME' + (cursor ? '&cursor=' + encodeURIComponent(cursor) : ''))
    expect(listed.status, listed.body).toBe(200)
    const body = JSON.parse(listed.body) as { items: { document: { title: string } }[]; next_cursor?: string | null; nextCursor?: string | null }
    for (const row of body.items) titles.add(row.document.title)
    cursor = body.next_cursor ?? body.nextCursor ?? null
  } while (cursor)
  return titles
}

const rail = (page: Page) => page.getByRole('complementary', { name: '주 메뉴' })

test('멀티홉 시연 문서 등록·게시 (운영팀 담당자)', async ({ browser }) => {
  const page = await signIn(browser, fixture.corpus[0].employee, fixture.corpus[0].department)
  await rail(page).getByRole('link', { name: '문서함' }).click()
  await expect(page.getByRole('button', { name: '업로드' })).toBeVisible()
  const uploaded = await uploadedTitles(page)
  for (const doc of fixture.corpus) {
    if (uploaded.has(doc.title)) continue
    await page.getByRole('button', { name: '업로드' }).click()
    const dialog = page.getByRole('dialog', { name: '문서 업로드' })
    await dialog.getByLabel('파일').setInputFiles({ name: doc.title + '.txt', mimeType: 'text/plain', buffer: Buffer.from(doc.body) })
    await dialog.getByLabel('제목').fill(doc.title)
    await dialog.getByRole('button', { name: '등록', exact: true }).click()
    const detail = page.getByRole('complementary', { name: '선택 문서 상세 및 권한 설정' })
    await expect(detail.getByText(doc.title)).toBeVisible()
    await expect(async () => {
      await page.reload()
      await page.getByText(doc.title, { exact: true }).first().click()
      await expect(detail.getByText('파싱 완료').first()).toBeVisible({ timeout: 2_000 })
    }).toPass({ timeout: 90_000 })
    await detail.getByRole('button', { name: '게시', exact: true }).click()
    await page.getByRole('dialog', { name: '게시', exact: true }).getByRole('button', { name: '게시', exact: true }).click()
    await expect(detail.getByText('게시하고 색인 작업을 요청했습니다.')).toBeVisible()
  }
  await page.context().close()
})

test('멀티홉 질문 묶음을 활성 파이프라인으로 평가', async ({ browser }) => {
  const page = await signIn(browser, '00104', '운영팀')
  let setId = ''
  await expect(async () => {
    const loaded = await api(page, 'POST', '/eval-sets', fixture.set)
    expect(loaded.status, loaded.body).toBe(200)
    setId = JSON.parse(loaded.body).eval_set_id
  }).toPass({ timeout: 300_000, intervals: [10_000] })
  const active = JSON.parse((await api(page, 'GET', '/pipelines')).body).active as string
  const run = await api(page, 'POST', '/pipelines/' + active + '/eval-runs', { eval_set_id: setId })
  expect(run.status, run.body).toBe(200)
  console.log(label + ': ' + run.body)
  await page.context().close()
})

test('검색 검증 화면: 그래프로 찾은 후보 표시', async ({ browser }) => {
  test.skip(!shots, 'EKL_SHOTS is required')
  const page = await signIn(browser, '00104', '운영팀')
  const question = fixture.set.items[0].question
  await page.goto('/query?q=' + encodeURIComponent(question))
  await expect(page.getByText(/근거 \d+건 확인됨|확인된 근거가 없습니다/)).toBeVisible({ timeout: 120_000 })
  await page.screenshot({ path: shots + '/graph-01-answer-' + label + '.png', fullPage: true })
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await page.getByRole('tab', { name: '검색 검증(추적)' }).click()
  // The newest request is listed first; it is the question asked above.
  await page.getByRole('button', { name: '추적', exact: true }).first().click()
  await expect(page.getByText(/1\. 검색 후보/)).toBeVisible()
  // The page scrolls inside its own panel, so take the parts of the trace in the viewport one at a time.
  await page.getByText(/^단계별 건수/).scrollIntoViewIfNeeded()
  await page.screenshot({ path: shots + '/graph-02-trace-' + label + '.png' })
  const graphHit = page.getByText(/지식그래프 \d단계/).first()
  if (await graphHit.count()) {
    await graphHit.evaluate((node) => node.scrollIntoView({ block: 'center' }))
    await page.screenshot({ path: shots + '/graph-03-candidates-' + label + '.png' })
  }
  await page.context().close()
})
