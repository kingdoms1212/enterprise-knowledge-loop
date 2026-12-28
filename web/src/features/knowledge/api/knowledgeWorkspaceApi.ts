// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S013] 2026-11-29 출처 개정 시 지식을 숨기지 않고 재검토 표시
// [S018] 2026-11-29 지식 상신 회수
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S073] 2026-12-28 AI 초안 원안과 사람 수정본
import { apiRequest } from '../../../common/api/client'
import { cursorPath, type CursorPage } from '../../../common/api/cursorPage'

export type KnowledgeDraftRow = {
  id: string; knowledgeId: string; title: string; versionNumber: number; kind: string; state: string
}

type Source = {
  documentId: string | null; issueId: string | null; title: string; versionNumber: number | null; locator: string | null
  current?: boolean; id?: string; role?: 'PRIMARY' | 'RELATED'
}

export type KnowledgeDraftDetail = {
  version: KnowledgeDraftRow; body: string; rowVersion: number; canEdit: boolean; canSubmit: boolean; canWithdraw?: boolean; canDistribute?: boolean
  approval: { id: string; state: string; rowVersion: number; canDecide: boolean; reason: string | null; kind?: string } | null
  sources: Source[]
  /** How an issue draft began: the AI original (kept as written) or the model's failure. Null for a person's draft. */
  ai_draft?: AiDraft | null
}

export type AiDraft = {
  drafted_by: 'AI' | 'TEMPLATE'; status: 'SUCCEEDED' | 'FAILED'; model: string | null; prompt: string
  title: string | null; body: string | null; error_code: string | null; edited: boolean; createdAt: string
}

export type ReviewDecision = 'APPROVE' | 'RETURN' | 'REJECT'
export type LineDepartment = { id: string; name: string | null }
export type ApprovalLinePreview = { agreements: LineDepartment[]; finalDepartment: LineDepartment; departments: LineDepartment[] }
export type LineAdjustments = { add: { department_id: string; reason: string }[]; exclude: { department_id: string; reason: string }[] }

export const knowledgeWorkspaceApi = {
  list: (view: 'drafts' | 'reviews', cursor: string | null, signal: AbortSignal) =>
    apiRequest<CursorPage<KnowledgeDraftRow>>(cursorPath('/knowledge/' + view, cursor), { signal }),
  detail: (version: string, signal: AbortSignal) =>
    apiRequest<KnowledgeDraftDetail>('/knowledge/versions/' + encodeURIComponent(version), { signal }),
  submit: (detail: KnowledgeDraftDetail, reason: string, adjustments: LineAdjustments = { add: [], exclude: [] }) =>
    apiRequest<{ step_id: string }>('/knowledge/' + encodeURIComponent(detail.version.knowledgeId)
      + '/versions/' + encodeURIComponent(detail.version.id) + '/submit', {
      method: 'POST', body: { reason, expected_version: detail.rowVersion,
        agreement_add: adjustments.add, agreement_exclude: adjustments.exclude },
    }),
  addSource: (detail: KnowledgeDraftDetail, documentVersion: string, locator: string) =>
    apiRequest<{ row_version: number }>('/knowledge/' + encodeURIComponent(detail.version.knowledgeId)
      + '/versions/' + encodeURIComponent(detail.version.id) + '/sources', {
      method: 'POST', body: { document_version_id: documentVersion, locator, expected_version: detail.rowVersion },
    }),
  removeSource: (detail: KnowledgeDraftDetail, source: string) =>
    apiRequest<{ row_version: number }>('/knowledge/' + encodeURIComponent(detail.version.knowledgeId)
      + '/versions/' + encodeURIComponent(detail.version.id) + '/sources/' + encodeURIComponent(source) + '/remove', {
      method: 'POST', body: { expected_version: detail.rowVersion },
    }),
  approvalLine: (detail: KnowledgeDraftDetail, signal?: AbortSignal) =>
    apiRequest<ApprovalLinePreview>('/knowledge/' + encodeURIComponent(detail.version.knowledgeId)
      + '/versions/' + encodeURIComponent(detail.version.id) + '/approval-line', { signal }),
  withdraw: (detail: KnowledgeDraftDetail, reason: string) =>
    apiRequest<{ version_id: string; row_version: number }>('/knowledge/' + encodeURIComponent(detail.version.knowledgeId)
      + '/versions/' + encodeURIComponent(detail.version.id) + '/withdraw', {
      method: 'POST', body: { reason, expected_version: detail.rowVersion },
    }),
  decide: (step: NonNullable<KnowledgeDraftDetail['approval']>, decision: ReviewDecision, reason: string, key: string) =>
    apiRequest<{ version_id: string; row_version: number; job_id?: string }>('/approval-steps/' + encodeURIComponent(step.id) + '/decision', {
      method: 'POST', body: { decision, reason: reason || null, expected_version: step.rowVersion }, idempotencyKey: key,
    }),
}
