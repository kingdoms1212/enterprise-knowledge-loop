// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'

const organization = '82000000-0000-0000-0000-000000000001'
const documentId = '82000000-0000-0000-0000-000000000054'
const versionId = '82000000-0000-0000-0000-000000000055'
const folderId = '82000000-0000-0000-0000-000000000060'
const issueId = '82000000-0000-0000-0000-000000000061'
const taskId = '82000000-0000-0000-0000-000000000097'
const draftId = '82000000-0000-0000-0000-000000000063'
const draftVersion = '82000000-0000-0000-0000-000000000064'
const approvalStep = '82000000-0000-0000-0000-000000000065'
const timestamp = '2026-01-15T08:00:00Z'
const assignments = [
  { id: 'a1', departmentId: 'd1', departmentName: '운영팀', assignmentType: 'PRIMARY' },
  { id: 'a2', departmentId: 'd2', departmentName: '품질팀', assignmentType: 'CONCURRENT' },
]

async function mockCore(page: Page) {
  const context = {
    organizationId: organization, accountId: 'actor', employmentId: 'employee', employeeNumber: '00042',
    displayName: '검증 사용자', assignmentId: null as string | null, contextRevision: 1,
  }
  let signedIn = false
  let uploaded = false
  let published = false
  let savedDraft: { body: string; revision: number; state: string } | null = null
  let received = false
  let triaged = false
  let relatedTask: { id: string; status: string; note: string; rowVersion: number } | null = null
  let decision: { description: string; reason: string; decidedAt: string } | null = null
  let outcome: { result: string; summary: string; state: string } | null = null
  const issueRow = () => ({ id: issueId, issueNo: 241, title: '문의 응답 지연', channel: 'MANUAL', piiStatus: 'CLEANED',
    state: !triaged ? 'ANALYSIS_FAILED' : outcome ? 'CLOSED' : decision ? 'DECIDED' : 'OPEN',
    closedReason: outcome ? 'RESOLVED' : null, closeType: outcome ? 'RESOLVED' : null, receivedAt: timestamp, synthetic: false })
  const document = {
    id: documentId, title: '운영 업무 매뉴얼', ownerDepartmentId: 'd1', folderId,
    currentVersionId: versionId, versionNumber: 1, parseStatus: 'PARSED', rowVersion: 1,
  }

  await page.route('**/api/v1/**', async (route) => {
    const request = route.request()
    const method = request.method()
    const path = new URL(request.url()).pathname.replace('/api/v1', '')
    if (path === '/authentication/csrf') {
      await route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', token: 'test-csrf' } })
      return
    }
    if (method !== 'GET') expect(request.headers()['x-csrf-token']).toBe('test-csrf')
    if (path === '/sessions' && method === 'POST') {
      expect(request.postDataJSON()).toEqual({ organization_id: organization, employee_number: '00042', password: 'test-pass' })
      signedIn = true
      await route.fulfill({ json: context })
      return
    }
    if (!signedIn) {
      await route.fulfill({ status: 401 })
      return
    }
    if (path === '/me') {
      await route.fulfill({ json: context })
      return
    }
    if (path === '/me/assignments') {
      await route.fulfill({ json: assignments })
      return
    }
    if (path === '/sessions/current/assignment' && method === 'PUT') {
      const body = request.postDataJSON()
      expect(body.expected_revision).toBe(context.contextRevision)
      context.assignmentId = body.assignment_id
      context.contextRevision += 1
      await route.fulfill({ json: context })
      return
    }
    if (path === '/document-library/capabilities') {
      await route.fulfill({ json: { upload: context.assignmentId === 'a1', manageFolders: false } })
      return
    }
    if (path === '/issues/capabilities') {
      await route.fulfill({ json: { intake: context.assignmentId === 'a1', csvImport: context.assignmentId === 'a1', triage: true } })
      return
    }
    if (path === '/issues/import' && method === 'POST') {
      expect(request.headers()['idempotency-key']).toBeTruthy()
      expect(request.headers()['content-type']).toMatch(/^multipart\/form-data;/)
      expect(request.postData()).toContain('title,body,product_code,received_at')
      await route.fulfill({ status: 202, json: { accepted_count: 1, duplicate_count: 1 } })
      return
    }
    if (path === '/issues' && method === 'GET') {
      await route.fulfill({ json: { items: received ? [issueRow()] : [], nextCursor: null } })
      return
    }
    if (path === '/issues/intake' && method === 'POST') {
      expect(request.headers()['idempotency-key']).toBeTruthy()
      expect(request.postDataJSON()).toMatchObject({ title: '문의 응답 지연', body: '원본 접수 문구',
        product_code: 'PORTAL', received_department_id: 'd1' })
      received = true
      await route.fulfill({ status: 202, json: { issue_id: issueId, job_id: 'job' } })
      return
    }
    if (path === '/issues/' + issueId && method === 'GET' && received) {
      await route.fulfill({ json: { issue: issueRow(), cleanText: '정제된 문의 내용', productCode: 'PORTAL', urgencyHint: null,
        rowVersion: !triaged ? 4 : outcome ? 2 : decision ? 1 : 0, proposal: null,
        department: triaged ? '운영팀' : null, type: triaged ? 'INQUIRY' : null, urgency: triaged ? 'NORMAL' : null,
        closeNote: null, decision, outcome, links: [], pendingTasks: relatedTask?.status === 'REQUESTED', knowledgeRequested: false,
        canTriage: !triaged, canReadRaw: false, canDecide: triaged && !outcome, canLink: false, canDraftKnowledge: false } })
      return
    }
    if (path === '/issues/' + issueId + '/similar' && method === 'GET') {
      await route.fulfill({ json: [{ issue: { ...issueRow(), id: 'similar-1', issueNo: 236, title: '문의 응답이 늦어요',
        state: 'OPEN' }, level: 'HIGH' }] })
      return
    }
    if (path === '/feedback' && method === 'POST') {
      expect(request.postDataJSON()).toEqual({ target: 'ANSWER', rag_request_id: 'rag-1', rating: 'NOT_HELPFUL',
        reason_code: 'OUTDATED' })
      await route.fulfill({ status: 201, json: { feedback_id: 'feedback-1', recorded: true } })
      return
    }
    if (path === '/issues/' + issueId + '/triage' && method === 'POST') {
      expect(request.postDataJSON()).toMatchObject({ type_final: 'INQUIRY', urgency_final: 'NORMAL',
        primary_department_id: 'd1', handler_id: 'actor', expected_version: 4 })
      triaged = true
      await route.fulfill({ json: { issue_id: issueId, row_version: 0 } })
      return
    }
    if (path === '/issues/' + issueId + '/department-tasks' && method === 'GET') {
      await route.fulfill({ json: {
        items: relatedTask ? [{ ...relatedTask, issueId, departmentId: 'd2', department: '품질팀', type: 'REVIEW', required: true }] : [],
        canRequest: !outcome, canManage: true, departments: [{ id: 'd2', name: '품질팀' }],
      } })
      return
    }
    if (path === '/issues/' + issueId + '/department-tasks' && method === 'POST') {
      expect(request.headers()['idempotency-key']).toBeTruthy()
      expect(request.postDataJSON()).toMatchObject({ department_id: 'd2', task_type: 'REVIEW', required: true })
      relatedTask = { id: taskId, status: 'REQUESTED', note: request.postDataJSON().request_note, rowVersion: 0 }
      await route.fulfill({ status: 201, json: { task_id: taskId, row_version: 0 } })
      return
    }
    if (path === '/department-tasks' && method === 'GET') {
      await route.fulfill({ json: [] })
      return
    }
    if (path === '/department-tasks/' + taskId + '/records' && method === 'GET') {
      await route.fulfill({ json: { canRespond: false, canWrite: false, canAddAction: false, entries: [] } })
      return
    }
    if (path === '/department-tasks/' + taskId + '/cancel' && method === 'POST' && relatedTask) {
      expect(request.postDataJSON()).toMatchObject({ expected_version: 0, reason: '중복 요청' })
      relatedTask = { ...relatedTask, status: 'CANCELLED', rowVersion: 1 }
      await route.fulfill({ json: { task_id: taskId, row_version: 1 } })
      return
    }
    if (path === '/issues/' + issueId + '/decisions' && method === 'POST') {
      const body = request.postDataJSON()
      expect(body.expected_version).toBe(0)
      decision = { description: body.decision, reason: body.reason, decidedAt: timestamp }
      await route.fulfill({ status: 201, json: { decision_id: 'decision', row_version: 1 } })
      return
    }
    if (path === '/issues/' + issueId + '/close' && method === 'POST') {
      expect(request.headers()['idempotency-key']).toBeTruthy()
      const body = request.postDataJSON()
      expect(body).toMatchObject({ close_type: 'RESOLVED', expected_version: 1, keep_as_knowledge: false,
        outcome: { result: 'SUCCESS', summary: '응답 지연이 해소되었습니다.' } })
      outcome = { ...body.outcome, state: 'DRAFT' }
      await route.fulfill({ json: { issue_id: issueId, row_version: 2 } })
      return
    }
    if (path === '/document-folders') {
      const folders = context.assignmentId === 'a1' && !new URL(request.url()).searchParams.has('parent_id')
        ? [{ folder: { id: folderId, name: '운영 매뉴얼', ownerDepartmentId: 'd1', parentId: null }, rowVersion: 0 }]
        : []
      await route.fulfill({ json: { items: folders, nextCursor: null } })
      return
    }
    if (path === '/documents' && method === 'GET') {
      await route.fulfill({ json: { items: context.assignmentId === 'a1' && uploaded ?
        [{ document, classificationLevel: 1, policyOrigin: 'INHERITED', updatedAt: '2026-01-15T08:00:00Z' }] : [], nextCursor: null } })
      return
    }
    if (path === '/documents/policy-preview') {
      expect(request.postDataJSON().folder_id).toBe(folderId)
      await route.fulfill({ json: { origin: 'INHERITED', sourceName: '운영 매뉴얼', classificationLevel: 1,
        sharingScope: 'DEPARTMENT', rules: [{ action: 'READ', effect: 'ALLOW' }] } })
      return
    }
    if (path === '/documents' && method === 'POST') {
      expect(request.headers()['idempotency-key']).toBeTruthy()
      expect(request.headers()['content-type']).toMatch(/^multipart\/form-data;/)
      expect(request.postData()).toContain('운영 업무 매뉴얼')
      expect(request.postData()).toContain(folderId)
      uploaded = true
      await route.fulfill({ status: 202, json: { document_id: documentId, row_version: 0, job_id: 'job' } })
      return
    }
    if (path === '/documents/' + documentId && context.assignmentId === 'a1') {
      await route.fulfill({ json: { document, versions: [{ id: versionId, versionNumber: 1, parseStatus: 'PARSED',
        publishState: published ? 'PUBLISHED' : 'DRAFT', createdAt: timestamp }],
        policy: { origin: 'TEMPLATE', classificationLevel: 1 }, actions: { publish: true } } })
      return
    }
    if (path === '/documents/' + documentId + '/versions/' + versionId + '/publish' && method === 'POST') {
      expect(request.headers()['idempotency-key']).toBeTruthy()
      published = true
      await route.fulfill({ json: { document_id: documentId, row_version: 2, job_id: 'index-job' } })
      return
    }
    if (path === '/knowledge' && method === 'POST') {
      expect(published).toBe(true)
      expect(request.headers()['idempotency-key']).toBeTruthy()
      expect(request.postDataJSON()).toEqual({ title: '운영 업무 매뉴얼', kind: 'REFERENCE', body: '색인 작업을 확인합니다.',
        source_refs: [{ source_role: 'PRIMARY', document_version_id: versionId, source_locator: '4쪽' }] })
      savedDraft = { body: '색인 작업을 확인합니다.', revision: 0, state: 'DRAFT' }
      await route.fulfill({ status: 201, json: { knowledge_id: draftId, version_id: draftVersion, row_version: 0 } })
      return
    }
    if (path === '/knowledge/' + draftId + '/versions/' + draftVersion && method === 'PATCH' && savedDraft) {
      expect(request.postDataJSON()).toEqual({ body: '색인 작업 시간도 확인합니다.', expected_version: 0 })
      savedDraft.body = request.postDataJSON().body
      savedDraft.revision = 1
      await route.fulfill({ json: { version_id: draftVersion, row_version: 1 } })
      return
    }
    const draftRow = { id: draftVersion, knowledgeId: draftId, title: document.title,
      versionNumber: 1, kind: 'REFERENCE', state: savedDraft?.state }
    if (path === '/knowledge/drafts' && method === 'GET') {
      await route.fulfill({ json: { items: savedDraft && context.assignmentId === 'a1' ? [draftRow] : [], nextCursor: null } })
      return
    }
    if (path === '/knowledge/reviews' && method === 'GET') {
      await route.fulfill({ json: { items: [], nextCursor: null } })
      return
    }
    if (path === '/knowledge/versions/' + draftVersion && method === 'GET' && savedDraft && context.assignmentId === 'a1') {
      const editable = savedDraft.state === 'DRAFT'
      await route.fulfill({ json: { version: draftRow, body: savedDraft.body, rowVersion: savedDraft.revision,
        canEdit: editable, canSubmit: editable, approval: editable ? null : { id: approvalStep, state: 'OPEN', rowVersion: 0, canDecide: false },
        sources: [{ documentId, issueId: null, title: document.title, versionNumber: 1, locator: '4쪽' }] } })
      return
    }
    if (path === '/knowledge/' + draftId + '/versions/' + draftVersion + '/approval-line' && method === 'GET') {
      await route.fulfill({ json: { agreements: [], finalDepartment: { id: 'd1', name: '운영팀' },
        departments: [{ id: 'd2', name: '품질팀' }] } })
      return
    }
    if (path === '/knowledge/' + draftId + '/versions/' + draftVersion + '/submit' && method === 'POST' && savedDraft) {
      expect(request.postDataJSON()).toEqual({ reason: '게시 근거 확인 요청', expected_version: 1, agreement_add: [],
        agreement_exclude: [] })
      savedDraft.state = 'REVIEW'
      savedDraft.revision += 1
      await route.fulfill({ json: { step_id: approvalStep } })
      return
    }
    if (path === '/distributions/inbox' || path === '/knowledge-candidates' || path === '/knowledge/review-due') {
      await route.fulfill({ json: path === '/distributions/inbox' ? { items: [], nextCursor: null } : [] })
      return
    }
    if (path === '/rag/queries' && method === 'POST') {
      expect(request.postDataJSON()).toEqual({ question: '검색 지연 점검 순서' })
      await route.fulfill({ json: context.assignmentId === 'a1'
        ? { request_id: 'rag-1', status: 'ANSWERED', outcome_reason: null, generation_mode: 'DUMMY', answer: '색인 작업을 확인하세요.',
          sources: [{ citation_key: 's1', document_id: documentId, title: document.title, version_number: 1, page: 4, paragraph: null }] }
        : { status: 'NO_EVIDENCE', outcome_reason: 'NO_EVIDENCE', sources: [] } })
      return
    }
    if (path === '/sessions/current' && method === 'DELETE') {
      signedIn = false
      await route.fulfill({ status: 204 })
      return
    }
    await route.fulfill({ status: 404 })
  })
}

async function login(page: Page, from = '/login') {
  await page.goto(from)
  await expect(page.getByRole('heading', { name: '사번 로그인' })).toBeVisible()
  await page.getByLabel('조직 ID').fill(organization)
  await page.getByRole('textbox', { name: /^사번/ }).fill('00042')
  await page.getByLabel('비밀번호').fill('test-pass')
  await page.getByRole('button', { name: '로그인', exact: true }).click()
  await expect(page.getByRole('heading', { name: '업무 소속 선택' })).toBeVisible()
  await page.getByRole('radio', { name: /운영팀/ }).check()
  await page.getByRole('button', { name: '이 소속으로 시작' }).click()
}


async function shot(page: Page, name: string) {
  if (process.env.EKL_SHOTS) await page.screenshot({ path: process.env.EKL_SHOTS + '/' + name + '.png', fullPage: true })
}

const rail = (page: Page) => page.getByRole('complementary', { name: '주 메뉴' })

async function expectNoHorizontalScroll(page: Page) {
  for (const width of [1440, 1024, 390]) {
    await page.setViewportSize({ width, height: 900 })
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  }
  await page.setViewportSize({ width: 1440, height: 900 })
}

test('업무 현황과 레일 메뉴의 반응형 배치·접근성', async ({ page }) => {
  await mockCore(page)
  await login(page)
  await expect(page.getByRole('heading', { name: '업무 현황', level: 1 })).toBeVisible()
  await expect(rail(page).getByRole('link', { name: 'VOC 이슈' })).toBeVisible()
  await shot(page, '00-main')
  await expect(rail(page).getByRole('link', { name: '운영 관리' })).toHaveCount(0)
  await expectNoHorizontalScroll(page)
  const audit = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()
  expect(audit.violations).toEqual([])
  await page.getByRole('searchbox').fill('검색 지연 점검 순서')
  await page.getByRole('searchbox').press('Enter')
  await expect(page).toHaveURL(/\/query\?q=/)
  await expect(page.getByText('색인 작업을 확인하세요.')).toBeVisible()
  await shot(page, '08-query')
})

test('문서 등록·게시, 지식 초안, 권한 기반 문서 질의', async ({ page }) => {
  await mockCore(page)
  await login(page, '/documents')
  await rail(page).getByRole('link', { name: '문서함' }).click()
  await page.getByRole('button', { name: '운영 매뉴얼', exact: true }).click()
  await page.getByRole('button', { name: '업로드' }).click()
  const dialog = page.getByRole('dialog', { name: '문서 업로드' })
  await dialog.getByLabel('파일').setInputFiles({ name: 'guide.txt', mimeType: 'text/plain', buffer: Buffer.from('example') })
  await dialog.getByLabel('제목').fill('운영 업무 매뉴얼')
  await expect(dialog.getByText('열람 허용')).toBeVisible()
  await dialog.getByRole('button', { name: '등록', exact: true }).click()
  await expect(page.getByText('문서를 등록했습니다.', { exact: false })).toBeVisible()
  const detail = page.getByRole('complementary', { name: '선택 문서 상세 및 권한 설정' })
  await expect(detail.getByText('운영 업무 매뉴얼')).toBeVisible()
  await expect(page.getByRole('navigation', { name: '열린 작업 탭' }).getByRole('link', { name: '문서함' })).toBeVisible()
  await detail.getByRole('button', { name: '닫기' }).click()
  await expect(detail.getByText('운영 업무 매뉴얼')).toHaveCount(0)
  await page.getByRole('button', { name: '운영 업무 매뉴얼' }).click()
  await expect(detail.getByRole('button', { name: '지식 초안 작성' })).toHaveCount(0)
  await shot(page, '10-documents')
  await detail.getByRole('button', { name: '게시', exact: true }).click()
  await page.getByRole('dialog', { name: '게시', exact: true }).getByRole('button', { name: '게시', exact: true }).click()
  await detail.getByRole('button', { name: '지식 초안 작성' }).click()
  const draft = page.getByRole('dialog', { name: '지식 초안 작성' })
  await draft.getByRole('button', { name: '초안 저장' }).click()
  await expect(draft.getByText('근거 위치를 입력해 주세요.')).toBeVisible()
  await draft.getByLabel('근거 위치').fill('4쪽')
  await draft.getByLabel('초안 본문').fill('색인 작업을 확인합니다.')
  await draft.getByRole('button', { name: '초안 저장' }).click()
  await expect(draft.getByText('지식 초안을 저장했습니다.')).toBeVisible()
  await draft.getByLabel('초안 본문').fill('색인 작업 시간도 확인합니다.')
  await draft.getByRole('button', { name: '본문 저장' }).click()
  await expect(draft.getByText('초안 본문을 저장했습니다.')).toBeVisible()
  await draft.getByRole('link', { name: '저장한 초안 열기' }).click()
  await expect(page.getByRole('textbox', { name: /^적용 조건/ })).toHaveValue('색인 작업 시간도 확인합니다.')
  await page.getByRole('button', { name: '올리기', exact: true }).click()
  const review = page.getByRole('dialog', { name: '지식 올리기' })
  await review.getByRole('textbox', { name: /^사유/ }).fill('게시 근거 확인 요청')
  await review.getByRole('button', { name: '지식 올리기' }).click()
  await expect(page.getByText('올렸습니다. 관련 부서 합의와 승인자 승인이 진행됩니다.')).toBeVisible()
  await shot(page, '07-knowledge')

  await rail(page).getByRole('link', { name: '문서·지식 질의' }).click()
  await page.getByRole('textbox', { name: '문서·지식 질문' }).fill('검색 지연 점검 순서')
  await page.getByRole('button', { name: '질문하기' }).click()
  await expect(page.getByText('테스트 답변')).toBeVisible()
  await expect(page.getByText('문서 · v1 · 4쪽')).toBeVisible()
  await page.getByRole('button', { name: '도움 안 됨' }).click()
  await page.getByRole('button', { name: '최신 절차가 아님' }).click()
  await expect(page.getByText('피드백을 남겼습니다.', { exact: false })).toBeVisible()
  await page.getByRole('link', { name: '운영 업무 매뉴얼' }).click()
  await expect(detail.getByText('운영 업무 매뉴얼')).toBeVisible()
  await expectNoHorizontalScroll(page)

  await page.getByLabel('업무 소속 선택').selectOption('a2')
  await expect(page.getByRole('heading', { name: '업무 현황', level: 1 })).toBeVisible()
  await expect(page.getByRole('navigation', { name: '열린 작업 탭' }).getByRole('link', { name: '문서함' })).toHaveCount(0)
  await page.goto('/documents?document=' + documentId)
  await expect(page.getByRole('alert')).toContainText('찾을 수 없음')
  await expect(page.getByText('운영 업무 매뉴얼')).toHaveCount(0)
  await rail(page).getByRole('link', { name: '문서·지식 질의' }).click()
  await expect(page.getByText('테스트 답변')).toHaveCount(0)
  await page.getByRole('textbox', { name: '문서·지식 질문' }).fill('검색 지연 점검 순서')
  await page.getByRole('button', { name: '질문하기' }).click()
  await expect(page.getByText('확인된 근거가 없습니다.')).toBeVisible()
  await shot(page, '08-no-evidence')
  await expect(page.getByText('운영 업무 매뉴얼')).toHaveCount(0)
  await page.getByRole('button', { name: '로그아웃' }).click()
  await expect(page.getByRole('heading', { name: '사번 로그인' })).toBeVisible()
})

test('VOC 이슈 반입·접수·분류 확정과 협업·종결', async ({ page }) => {
  await mockCore(page)
  await login(page)
  await rail(page).getByRole('link', { name: 'VOC 이슈' }).click()
  await page.getByRole('button', { name: 'CSV 반입' }).click()
  const csv = page.getByRole('dialog', { name: 'VOC CSV 반입' })
  await csv.getByLabel('CSV 파일').setInputFiles({
    name: 'voc.csv', mimeType: 'text/csv',
    buffer: Buffer.from('title,body,product_code,received_at\n문의,본문,PORTAL,2026-01-15T08:00:00Z'),
  })
  await csv.getByRole('button', { name: '반입', exact: true }).click()
  await expect(page.getByText('반입 1건, 중복 1건을 처리했습니다.')).toBeVisible()
  await page.getByRole('button', { name: '테스트 접수' }).click()
  const intake = page.getByRole('dialog', { name: '새 VOC 접수' })
  await intake.getByLabel('제목').fill('문의 응답 지연')
  await intake.getByLabel('제품·서비스 코드').fill('PORTAL')
  await intake.getByLabel('VOC 원문').fill('원본 접수 문구')
  await intake.getByRole('button', { name: '접수', exact: true }).click()
  await expect(page.getByText('정제된 문의 내용')).toBeVisible()
  await expect(page.getByText('원본 접수 문구')).toHaveCount(0)
  await expect(page.getByText('문의 응답이 늦어요')).toBeVisible()
  await expect(page.getByText('많이 비슷함')).toBeVisible()
  await expect(page.getByRole('navigation', { name: '열린 작업 탭' }).getByText('VOC-0241')).toBeVisible()
  await shot(page, '03-triage')
  await page.getByRole('button', { name: '분류 확정', exact: true }).click()

  await expect(page.getByRole('heading', { name: '문의 응답 지연', level: 1 })).toBeVisible()
  await expect(page.getByRole('tab', { name: '처리' })).toHaveAttribute('aria-selected', 'true')
  await page.getByRole('button', { name: '처리 결정 기록' }).click()
  const decision = page.getByRole('dialog', { name: '사람 결정 기록' })
  await decision.getByLabel('결정 내용').fill('응답 큐 설정을 조정합니다.')
  await decision.getByLabel('결정 사유').fill('응답 지연을 줄이기 위해서입니다.')
  await decision.getByRole('button', { name: '결정 저장' }).click()
  await expect(page.getByText('응답 큐 설정을 조정합니다.').first()).toBeVisible()
  await shot(page, '04-in-progress')

  await page.getByRole('tab', { name: '협업' }).click()
  await page.getByRole('button', { name: '협업 요청', exact: true }).click()
  const task = page.getByRole('dialog', { name: '협업 요청' })
  await task.getByLabel('대상 부서').selectOption('d2')
  await task.getByLabel('업무 유형').selectOption('REVIEW')
  await task.getByLabel('요청 내용').fill('재현 결과를 확인해 주세요.')
  await task.getByRole('button', { name: '요청 보내기' }).click()
  await expect(page.getByText('재현 결과를 확인해 주세요.')).toBeVisible()
  await shot(page, '04-collab')
  await page.getByRole('tab', { name: '처리' }).click()
  await expect(page.getByRole('button', { name: '종결', exact: true })).toBeDisabled()
  await page.getByRole('tab', { name: '협업' }).click()
  await page.getByRole('button', { name: '업무 기록 열기' }).click()
  await page.getByRole('button', { name: '요청 취소', exact: true }).click()
  const cancel = page.getByRole('dialog', { name: '요청 취소' })
  await cancel.getByLabel('사유').fill('중복 요청')
  await cancel.getByRole('button', { name: '요청 취소 확인' }).click()
  await expect(page.getByText('취소', { exact: true })).toBeVisible()

  await page.getByRole('tab', { name: '처리' }).click()
  await page.getByLabel(/^처리 결과/).fill('응답 지연이 해소되었습니다.')
  await page.getByRole('button', { name: '종결', exact: true }).click()
  await expect(page.getByRole('heading', { name: '확정된 종결 결과' })).toBeVisible()
  await shot(page, '06-closed')
  await expect(page.getByText('응답 지연이 해소되었습니다.')).toBeVisible()
  await expect(page.getByRole('button', { name: '종결', exact: true })).toHaveCount(0)
  await expectNoHorizontalScroll(page)
})

test('업무 소속 회수와 세션 만료 때 원래 화면에서 이동', async ({ page }) => {
  await mockCore(page)
  await login(page)
  await expect(page.getByRole('heading', { name: '업무 현황', level: 1 })).toBeVisible()

  let expired = false
  await page.route('**/api/v1/me', async (route) => {
    if (expired) {
      await route.fulfill({ status: 401, contentType: 'application/problem+json', body: '{"code":"SESSION_REQUIRED"}' })
      return
    }
    await route.fulfill({ json: { organizationId: organization, accountId: 'actor', employmentId: 'employee',
      employeeNumber: '00042', displayName: '검증 사용자', assignmentId: null, contextRevision: 2 } })
  })
  await page.route('**/api/v1/knowledge/drafts', (route) => route.fulfill({
    status: 403, contentType: 'application/problem+json', body: '{"code":"ASSIGNMENT_REQUIRED"}',
  }))
  await rail(page).getByRole('link', { name: '지식 승인' }).click()
  await expect(page.getByRole('heading', { name: '업무 소속 선택' })).toBeVisible()
  expired = true
  await page.reload()
  await expect(page.getByRole('heading', { name: '사번 로그인' })).toBeVisible()
})

test('운영 관리에서 실패 작업 재처리와 평가 관문 통과 버전을 적용', async ({ page }) => {
  await mockCore(page)
  const job = '82000000-0000-0000-0000-000000000097'
  let state = 'FAILED'
  let active = 'pipeline-1'
  await page.route('**/api/v1/operations/capabilities', (route) => route.fulfill({ json: { operations: true } }))
  await page.route('**/api/v1/operations', (route) => route.fulfill({ json: {
    canRetry: true, distributions: [],
    jobs: [{ id: job, resourceId: documentId, resourceType: 'DOCUMENT', event: 'ParseRequested', state, attempts: 1, error: null,
      createdAt: timestamp }],
  } }))
  await page.route('**/api/v1/jobs/' + job + '/retry', async (route) => {
    expect(route.request().postDataJSON()).toEqual({ reason: '파서 설정 복구' })
    expect(route.request().headers()['idempotency-key']).toBeTruthy()
    state = 'PENDING'
    await route.fulfill({ status: 202, json: { job_id: job } })
  })
  for (const path of ['policy-change-requests', 'org-change-events', 'emergency-access-requests', 'admin/no-reader-items']) {
    await page.route('**/api/v1/' + path, (route) => route.fulfill({ status: 403 }))
  }
  await page.route('**/api/v1/pipelines', (route) => route.fulfill({ json: {
    active, history: [],
    coverage: [{ pipeline: 'pipeline-1', total: 3, keywordReady: 3, vectorReady: 3 },
      { pipeline: 'pipeline-2', total: 3, keywordReady: 3, vectorReady: 3 }],
    sets: [{ id: 'holdout-set', task: 'ACL_LEAK', split: 'HOLDOUT', version: 1, items: 12 }],
    feedback: [{ id: 'feedback-1', rating: 'NOT_HELPFUL', reason_code: 'OUTDATED', reason: '절차가 바뀜', created_at: '2026-12-09T03:00:00Z',
      author: '00101 김지원', request_status: 'ANSWERED', outcome_reason: null, retrieval_config: 'HYBRID_MODEL', promoted: false }],
    pipelines: [{ id: 'pipeline-1', code: '기존 검색', backend: 'PGVECTOR_FTS' },
      { id: 'pipeline-2', code: '후보 검색', backend: 'PGVECTOR_FTS' }],
    runs: [{ id: 'compliant-run', pipeline: 'pipeline-2', task: 'ACL_LEAK', split: 'HOLDOUT', verdict: 'PASS',
      leaks: 0, securityPassed: true, metrics: null, criteria: null }],
  } }))
  await page.route('**/api/v1/feedback/feedback-1/eval-items', async (route) => {
    expect(route.request().postDataJSON()).toEqual({ question: '환불 지연 안내 기준은?', expected: ['환불 지연 안내 기준'], forbidden: [] })
    await route.fulfill({ json: { eval_set_id: 'dev-set', version: 1, items: 1 } })
  })
  await page.route('**/api/v1/pipelines/pipeline-2/eval-runs', async (route) => {
    expect(route.request().postDataJSON()).toEqual({ eval_set_id: 'holdout-set' })
    await route.fulfill({ json: { id: 'compliant-run', verdict: 'PASS', leaks: 0, securityPassed: true, metrics: '{}' } })
  })
  await page.route('**/api/v1/pipelines/pipeline-2/activate', async (route) => {
    expect(route.request().postDataJSON()).toEqual({
      reason: '격리 평가 통과 확인', expected_active_version: 'pipeline-1', gate_eval_run_id: 'compliant-run',
    })
    active = 'pipeline-2'
    await route.fulfill({ json: { activation_id: 'activated' } })
  })

  await login(page)
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await expect(page.getByRole('tab', { name: '긴급 열람' })).toHaveCount(0)
  await page.getByRole('tab', { name: '실패 작업 재처리' }).click()
  await page.getByRole('button', { name: '재처리', exact: true }).click()
  const retry = page.getByRole('dialog', { name: '실패 작업 재처리' })
  await retry.getByLabel('사유').fill('파서 설정 복구')
  await retry.getByRole('button', { name: '확인', exact: true }).click()
  await expect(page.getByText('PENDING', { exact: true })).toBeVisible()
  await shot(page, '11-ops-retry')
  await page.getByRole('tab', { name: '파이프라인·평가 관문' }).click()
  await page.getByLabel('구성 버전').selectOption('pipeline-2')
  await expect(page.getByText(/후보 색인 3\/3건 · 벡터 3\/3건 · 평가 준비 완료/)).toBeVisible()
  await page.getByLabel('평가 질문 묶음').selectOption('holdout-set')
  await page.getByRole('button', { name: '평가 실행', exact: true }).click()
  await expect(page.getByText('평가 PASS · 권한 누출 0건')).toBeVisible()
  await page.getByRole('table', { name: '답변 피드백' }).getByRole('button', { name: '평가 질문으로' }).click()
  const promote = page.getByRole('dialog', { name: '피드백을 평가 질문으로' })
  await promote.getByLabel('평가 질문').fill('환불 지연 안내 기준은?')
  await promote.getByLabel('찾아야 하는 문서·지식 제목').fill('환불 지연 안내 기준')
  await promote.getByRole('button', { name: '등록', exact: true }).click()
  await expect(page.getByText(/DEV v1 묶음을 만들었습니다 \(1문항\)/)).toBeVisible()
  await expect(page.getByRole('button', { name: '통과한 평가를 선택하세요' })).toBeDisabled()
  await page.getByLabel(/^통과한 검증 실행/).selectOption('compliant-run')
  await page.getByRole('button', { name: '후보 검색 활성화' }).click()
  const pipeline = page.getByRole('dialog', { name: '검색 파이프라인 활성화' })
  await pipeline.getByLabel('사유').fill('격리 평가 통과 확인')
  await pipeline.getByRole('button', { name: '확인', exact: true }).click()
  await expect(page.getByText('현재 활성 후보 검색')).toBeVisible()
  await shot(page, '11-ops-pipeline')
})

// [S053] search trace charts: counts, stage times and rank movement, with an unreadable source drawn without title
test('검색 검증 화면의 단계별 건수·시간·순위 이동 그래프', async ({ page }) => {
  await mockCore(page)
  await page.route('**/api/v1/operations/capabilities', (route) => route.fulfill({ json: { operations: true } }))
  await page.route('**/api/v1/operations', (route) => route.fulfill({ json: { canRetry: false, distributions: [], jobs: [] } }))
  for (const path of ['policy-change-requests', 'org-change-events', 'emergency-access-requests', 'admin/no-reader-items']) {
    await page.route('**/api/v1/' + path, (route) => route.fulfill({ status: 403 }))
  }
  await page.route('**/api/v1/pipelines', (route) => route.fulfill({ json: {
    active: 'pipeline-1', history: [], runs: [], coverage: [], sets: [], feedback: [], pipelines: [{ id: 'pipeline-1', code: 'demo-v2-model', backend: 'PGVECTOR_FTS' }],
  } }))
  const summary = { id: 'trace-1', createdAt: timestamp, requester: '김지원', status: 'ANSWERED', reason: null,
    config: 'HYBRID_MODEL', latencyMs: 8420, retrieved: 6, reranked: 4, context: 3, cited: 2 }
  await page.route('**/api/v1/rag-requests?**', (route) => route.fulfill({ json: [summary] }))
  const source = (stage: string, rank: number, ref: string, extra: object = {}) => ({ stage, rank, score: 0.03,
    keywordRank: null, vectorRank: null, citationKey: null, chunkRef: ref, resourceType: 'KNOWLEDGE_VERSION',
    readable: true, title: '야간 색인 지연 대응 ' + ref.slice(0, 2), versionNumber: 1, snippet: '야간 색인 종료 시각 확인', ...extra })
  const hidden = { readable: false, title: null, snippet: null, versionNumber: null, resourceType: 'DOCUMENT' }
  await page.route('**/api/v1/rag-requests/trace-1', (route) => route.fulfill({ json: {
    summary, pipeline: 'demo-v2-model', policyEpoch: 4, filterAclCount: 2, generationMode: 'MODEL', flags: [],
    inputTokens: 512, outputTokens: 64,
    stageMs: { generate: 7900, search: 14, filter: 5, rerank: 420, embed: 81 },
    sources: [
      source('RETRIEVED', 1, 'a1a1a1a1a1', { keywordRank: 2, vectorRank: 1 }),
      source('RETRIEVED', 2, 'b2b2b2b2b2', { keywordRank: 1, vectorRank: 3, ...hidden }),
      source('RETRIEVED', 3, 'c3c3c3c3c3', { keywordRank: 3, vectorRank: 2 }),
      source('RETRIEVED', 4, 'd4d4d4d4d4', { keywordRank: 6, vectorRank: 4 }),
      source('RETRIEVED', 5, 'e5e5e5e5e5', { keywordRank: 4 }),
      source('RETRIEVED', 6, 'f6f6f6f6f6', { vectorRank: 5 }),
      source('RERANKED', 1, 'c3c3c3c3c3', { score: 0.91 }), source('RERANKED', 2, 'a1a1a1a1a1', { score: 0.84 }),
      source('RERANKED', 3, 'b2b2b2b2b2', { score: 0.42, ...hidden }), source('RERANKED', 4, 'f6f6f6f6f6', { score: 0.2 }),
      source('CONTEXT', 1, 'c3c3c3c3c3', { citationKey: 's1' }), source('CONTEXT', 2, 'a1a1a1a1a1', { citationKey: 's2' }),
      source('CONTEXT', 3, 'b2b2b2b2b2', { citationKey: 's3', ...hidden }),
      source('CITED', 1, 'c3c3c3c3c3', { citationKey: 's1' }), source('CITED', 2, 'a1a1a1a1a1', { citationKey: 's2' }),
    ],
  } }))

  await login(page)
  await rail(page).getByRole('link', { name: '운영 관리' }).click()
  await page.getByRole('tab', { name: '검색 검증(추적)' }).click()
  await page.getByRole('button', { name: '추적', exact: true }).click()
  await expect(page.getByRole('img', { name: /검색 후보 \(키워드·벡터 → RRF\) 6건, 모델 재정렬 4건, 재확인 후 LLM 문맥 3건, 인용 2건/ })).toBeVisible()
  // Pipeline order, whatever order the stored jsonb returned the keys in.
  await expect(page.getByRole('img', { name: '권한 필터 5ms, 질문 임베딩 81ms, 검색·RRF 14ms, 재정렬 420ms, 생성·재확인 7900ms' })).toBeVisible()
  await expect(page.getByText('가장 오래 걸린 단계: 생성·재확인')).toBeVisible()
  const ranks = page.getByRole('img', { name: /키워드 순위/ })
  await expect(ranks).toHaveAttribute('aria-label', /#2 열람 권한 없음: 키워드 순위 1, 벡터 순위 3, RRF 순위 2, 재정렬 순위 3, LLM 문맥 3/)
  await expect(ranks).not.toHaveAttribute('aria-label', /야간 색인 지연 대응 b2/)
  await shot(page, '12-trace-charts')
})
