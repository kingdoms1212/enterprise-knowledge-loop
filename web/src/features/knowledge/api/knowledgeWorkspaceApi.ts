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
