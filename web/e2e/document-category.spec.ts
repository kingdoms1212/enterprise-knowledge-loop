// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격: 올리면 AI가 제안하고, 올린 사람이 제안과 다르게 확정하려면 사유를 쓴다
import { expect, test } from '@playwright/test'
import type { Browser } from '@playwright/test'

/**
 * Live check against the local stack (Core with the AI service on). The operations member uploads a short procedure
 * document; once it is parsed the AI suggests a category, and the member confirms another one with a reason. The
 * document stays a draft (never published), so search is not changed by it. Suggestions are made oldest version
 * first, so on a database with many unsuggested documents this waits for them.
 */
const base = process.env.EKL_LIVE_URL
const password = process.env.EKL_LIVE_PASSWORD ?? ''
const shots = process.env.EKL_SHOTS
const organization = '90000000-0000-0000-0000-000000000001'

test.skip(!base || !password, 'EKL_LIVE_URL and EKL_LIVE_PASSWORD are required')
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

test('올린 문서에 AI 성격 제안이 붙고 사람이 사유와 함께 확정한다', async ({ browser }) => {
  const page = await signIn(browser, '00104', '운영팀')
  const title = '회의실 프로젝터 연결 ' + new Date().toISOString().slice(0, 19)
  const body = '회의실 벽면의 HDMI 선을 노트북에 꽂는다.\n리모컨의 입력 버튼으로 HDMI 1을 고른다.\n화면이 나오지 않으면 노트북에서 디스플레이 복제를 켠다.'
  await page.getByRole('complementary', { name: '주 메뉴' }).getByRole('link', { name: '문서함' }).click()
  await page.getByRole('button', { name: '업로드' }).click()
  const dialog = page.getByRole('dialog', { name: '문서 업로드' })
  await dialog.getByLabel('파일').setInputFiles({ name: 'projector.txt', mimeType: 'text/plain', buffer: Buffer.from(body) })
  await dialog.getByLabel('제목').fill(title)
  await dialog.getByRole('button', { name: '등록', exact: true }).click()
  const detail = page.getByRole('complementary', { name: '선택 문서 상세 및 권한 설정' })
  await expect(detail.getByText(title)).toBeVisible()
  await expect(async () => {
    await page.reload()
    await page.getByText(title, { exact: true }).first().click()
    await expect(detail.getByText(/^AI 제안:/)).toBeVisible({ timeout: 2_000 })
  }).toPass({ timeout: 800_000, intervals: [10_000] })
  const suggested = (await detail.getByText(/^AI 제안:/).innerText()).replace('AI 제안: ', '')
  console.log('suggested: ' + suggested)
  const other = suggested === '기타' ? '공지·안내' : '기타'
  await detail.getByLabel('성격 확정').selectOption({ label: other })
  await expect(detail.getByRole('button', { name: '성격 확정' })).toBeDisabled()
  await detail.getByLabel('AI 제안과 다르게 정한 이유').fill('e2e 확인용: 제안과 다른 값을 고름')
  if (shots) await page.screenshot({ path: shots + '/document-category-form.png' })
  await detail.getByRole('button', { name: '성격 확정' }).click()
  await expect(detail.getByText('문서 성격을 확정했습니다.')).toBeVisible()
  await expect(detail.getByText('AI 제안과 다르게 정한 이유: e2e 확인용: 제안과 다른 값을 고름')).toBeVisible()
  if (shots) await page.screenshot({ path: shots + '/document-category-confirmed.png' })
})
