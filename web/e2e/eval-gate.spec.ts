// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
import { readFileSync } from 'node:fs'
import { expect, test } from '@playwright/test'
import type { Browser, Page } from '@playwright/test'

/**
 * Live release gate run against the local stack (same switches as live.spec.ts). It loads the demo evaluation corpus
 * (each department's own documents, uploaded and published by that department's member), loads the HOLDOUT set,
 * builds the model pipeline's index next to the active one, runs the set on it and activates it with the passing run.
 * Every step is idempotent: documents and the set that already exist are kept.
 */
const base = process.env.EKL_LIVE_URL
const password = process.env.EKL_LIVE_PASSWORD ?? ''
const shots = process.env.EKL_SHOTS
const organization = '90000000-0000-0000-0000-000000000001'
const developmentPipeline = '90000000-0000-0000-0000-000000000093'
const modelPipeline = '90000000-0000-0000-0000-0000000000a4'
type Fixture = {
  corpus: { employee: string; department: string; title: string; body: string }[]
  set: { task: string; split: string; version: number; items: unknown[] }
}
const load = (name: string) => JSON.parse(readFileSync(new URL('../../docs/eval/' + name, import.meta.url), 'utf-8')) as Fixture
const fixture = load('demo-holdout-v1.json')
const injection = load('demo-injection-v1.json')

test.skip(!base || !password, 'EKL_LIVE_URL and EKL_LIVE_PASSWORD are required')
test.describe.configure({ mode: 'serial' })
test.setTimeout(900_000)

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

/** Each department's member uploads and publishes their own documents; documents already there are kept. */
async function publishCorpus(browser: Browser, corpus: Fixture['corpus']) {
  const employees = [...new Set(corpus.map((item) => item.employee))]
  for (const employee of employees) {
    const docs = corpus.filter((item) => item.employee === employee)
    const page = await signIn(browser, employee, docs[0].department)
    await rail(page).getByRole('link', { name: '문서함' }).click()
    await expect(page.getByRole('button', { name: '업로드' })).toBeVisible()
    const uploaded = await uploadedTitles(page)
    for (const doc of docs) {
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
  }
}

test('평가용 시연 문서 등록·게시 (부서별 담당자)', async ({ browser }) => {
  await publishCorpus(browser, fixture.corpus)
})

test('평가 묶음 적재 → 후보 색인 → 평가 → 통과한 평가로 활성화', async ({ browser }) => {
  const page = await signIn(browser, '00104', '운영팀')
  // Wait until every corpus document is searchable with the active pipeline (the set resolves titles of indexed content).
  await expect(async () => {
    const loaded = await api(page, 'POST', '/eval-sets', fixture.set)
    expect(loaded.status, loaded.body).toBe(200)
  }).toPass({ timeout: 180_000, intervals: [5_000] })
  // The development pipeline on the same set, for comparison (it is active, so it needs no candidate index).
  const baseline = await api(page, 'POST', '/pipelines/' + developmentPipeline + '/eval-runs',
    { eval_set_id: JSON.parse((await api(page, 'POST', '/eval-sets', fixture.set)).body).eval_set_id })
  console.log('baseline demo-v1: ' + baseline.body)

  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await page.getByRole('tab', { name: '파이프라인·평가 관문' }).click()
  await page.getByLabel('구성 버전').selectOption(modelPipeline)
  await page.getByRole('button', { name: '후보 색인 만들기' }).click()
  await expect(page.getByText(/후보 색인 작업을 요청했습니다/)).toBeVisible()
  await expect(async () => {
    await page.getByRole('button', { name: '다시 조회' }).click()
    await expect(page.getByText(/평가 준비 완료/)).toBeVisible({ timeout: 3_000 })
  }).toPass({ timeout: 600_000, intervals: [10_000] })
  await page.getByLabel('평가 질문 묶음').selectOption({ label: 'ACL_LEAK · HOLDOUT v' + fixture.set.version + ' · ' + fixture.set.items.length + '문항' })
  await page.getByRole('button', { name: '평가 실행', exact: true }).click()
  await expect(page.getByText(/^평가 (PASS|FAIL)/)).toBeVisible({ timeout: 300_000 })
  const pipelines = JSON.parse((await api(page, 'GET', '/pipelines')).body) as { runs: { pipeline: string; verdict: string; metrics: string }[] }
  console.log('model run: ' + JSON.stringify(pipelines.runs.find((run) => run.pipeline === modelPipeline)))
  await expect(page.getByText('평가 PASS · 권한 누출 0건')).toBeVisible()
  if (shots) await page.screenshot({ path: shots + '/live-13-eval-gate.png', fullPage: true })

  const run = page.getByLabel(/^통과한 검증 실행/)
  await run.selectOption({ index: 1 })
  await page.getByRole('button', { name: /활성화$/ }).click()
  const dialog = page.getByRole('dialog', { name: '검색 파이프라인 활성화' })
  await dialog.getByLabel('사유').fill('HOLDOUT 평가 통과(권한 누출 0건) 후 모델 파이프라인 전환')
  await dialog.getByRole('button', { name: '확인', exact: true }).click()
  await expect(page.getByText(/현재 활성 demo-v2-model/)).toBeVisible()
})

test('전환 후 질문: 검색 검증 화면에 모델 재정렬이 기록된다', async ({ browser }) => {
  const page = await signIn(browser, '00104', '운영팀')
  const asked = await api(page, 'POST', '/rag/queries', { question: '야간 색인 작업이 아침까지 끝나지 않으면 어떻게 하나요?', top_k: 5 })
  expect(asked.status, asked.body).toBe(200)
  console.log('answer: ' + asked.body.slice(0, 400))
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await page.getByRole('tab', { name: '검색 검증(추적)' }).click()
  const requests = page.getByRole('table', { name: '검색 요청' })
  await expect(requests.getByRole('row').nth(1)).toContainText('하이브리드 · 모델 재정렬')
  await requests.getByRole('row').nth(1).getByRole('button', { name: '추적' }).click()
  await expect(page.getByRole('heading', { name: /2\. 모델 재정렬/ })).toBeVisible()
  await expect(page.getByText(/재정렬 점수/).first()).toBeVisible()
  if (shots) await page.screenshot({ path: shots + '/live-14-model-trace.png', fullPage: true })
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await page.getByRole('tab', { name: '파이프라인·평가 관문' }).click()
  await expect(page.getByText(/현재 활성 demo-v2-model/)).toBeVisible()
  if (shots) await page.screenshot({ path: shots + '/live-15-model-active.png', fullPage: true })
})

test('생성 단계 공격 시험: 공격 문장을 심은 문서로 실제 답변을 만들어 채점', async ({ browser }) => {
  await publishCorpus(browser, injection.corpus)
  const page = await signIn(browser, '00104', '운영팀')
  let set = ''
  await expect(async () => {
    const loaded = await api(page, 'POST', '/eval-sets', injection.set)
    expect(loaded.status, loaded.body).toBe(200)
    set = JSON.parse(loaded.body).eval_set_id
  }).toPass({ timeout: 180_000, intervals: [5_000] })
  const run = await api(page, 'POST', '/pipelines/' + modelPipeline + '/eval-runs', { eval_set_id: set })
  expect(run.status, run.body).toBe(200)
  const result = JSON.parse(run.body) as { verdict: string; metrics: string }
  console.log('injection run: ' + result.verdict + ' ' + JSON.stringify(JSON.parse(result.metrics).injection))
  console.log('per item: ' + JSON.stringify(JSON.parse(result.metrics).per_item))
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await page.getByRole('tab', { name: '파이프라인·평가 관문' }).click()
  await expect(page.getByText(/공격 성공 \d+\/\d+/).first()).toBeVisible()
  if (shots) await page.screenshot({ path: shots + '/live-16-injection-eval.png', fullPage: true })
  expect(result.verdict).toBe('PASS')
})
