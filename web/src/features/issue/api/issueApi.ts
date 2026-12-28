// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
import { apiRequest } from '../../../common/api/client'
import { cursorPath } from '../../../common/api/cursorPage'
import type { CursorPage } from '../../../common/api/cursorPage'

/** VOC 한 건 = 이슈 한 건 (ADR18). One protected resource from intake to close. */
export type IssueState = 'RECEIVED' | 'CLEANING' | 'QUARANTINED' | 'ANALYZED' | 'ANALYSIS_FAILED'
  | 'OPEN' | 'COLLECTING_OPINIONS' | 'DECIDED' | 'IN_ACTION' | 'CLOSED'

export type IssueRow = {
  id: string; issueNo: number; title: string | null; state: IssueState; channel: string | null; piiStatus: string | null
  closedReason: string | null; closeType: string | null; receivedAt: string; synthetic: boolean
}
export type LinkType = 'DUPLICATE_OF' | 'RELATES_TO' | 'BLOCKS' | 'CAUSED_BY'
export type IssueLink = {
  id: string; type: LinkType; direction: 'IN' | 'OUT'; issueId: string; issueNo: number; title: string | null
  state: IssueState; note: string | null
}
export type IssueDetail = {
  issue: IssueRow; cleanText: string | null; productCode: string | null; urgencyHint: string | null; rowVersion: number
  // [S071] mode: MODEL(로컬 LLM) · RULE(키워드 규칙) · RULE_FALLBACK(AI 실패, 규칙 결과·수동 확인). references는 지금 열 수 있는 것만
  proposal: {
    type: string; urgency: string; department: string | null; mode: string | null; relatedDepartments: string[]
    references: { id: string; title: string }[]; reason: string | null; manualCheck: boolean; promptVersion: string | null
  } | null
  department: string | null; type: string | null; urgency: string | null; closeNote: string | null
  decision: { description: string; reason: string; decidedAt: string } | null
  outcome: { result: string; summary: string; state: string } | null
  links: IssueLink[]; pendingTasks: boolean; knowledgeRequested: boolean
  canTriage: boolean; canReadRaw: boolean; canDecide: boolean; canLink: boolean; canDraftKnowledge: boolean
}
export type SimilarIssue = { issue: IssueRow; level: 'HIGH' | 'MEDIUM' }
export type IssueCapabilities = { intake: boolean; csvImport: boolean; triage: boolean }
export type IssueIntake = { title: string; body: string; product_code: string; received_department_id: string; received_at: string }
export type IssueTriage = {
  type_final: string; urgency_final: string; primary_department_id: string; handler_id: string
  override_reason?: string; expected_version: number
}
export type IssueClose = {
  close_type: 'AI_REFERENCE' | 'RESOLVED' | 'NO_REPLY_NEEDED'; close_note?: string
  outcome?: { result: string; summary: string; applicability?: string; limitations?: string }
  applied_reference?: { document_version_id?: string; knowledge_version_id?: string; reason: string }
  keep_as_knowledge: boolean; expected_version: number
}

const path = (id: string, suffix = '') => '/issues/' + encodeURIComponent(id) + suffix

export const issueApi = {
  list: (cursor: string | null, signal?: AbortSignal) => apiRequest<CursorPage<IssueRow>>(cursorPath('/issues', cursor), { signal }),
  detail: (id: string, signal?: AbortSignal) => apiRequest<IssueDetail>(path(id), { signal }),
  similar: (id: string, signal?: AbortSignal) => apiRequest<SimilarIssue[]>(path(id, '/similar'), { signal }),
  raw: (id: string, signal?: AbortSignal) => apiRequest<{ title: string | null; body: string }>(path(id, '/raw'), { signal }),
  capabilities: (signal?: AbortSignal) => apiRequest<IssueCapabilities>('/issues/capabilities', { signal }),
  intake: (body: IssueIntake, idempotencyKey: string) =>
    apiRequest<{ issue_id: string; job_id: string }>('/issues/intake', { method: 'POST', body, idempotencyKey }),
  importCsv: (file: File, department: string, idempotencyKey: string) => {
    const body = new FormData()
    body.append('file', file)
    body.append('department_id', department)
    return apiRequest<{ accepted_count: number; duplicate_count: number }>('/issues/import', { method: 'POST', body, idempotencyKey })
  },
  createSamples: (idempotencyKey: string) =>
    apiRequest<{ issue_ids: string[] }>('/demo/sample-issues', { method: 'POST', idempotencyKey }),
  triage: (id: string, body: IssueTriage, idempotencyKey: string) =>
    apiRequest<{ issue_id: string; row_version: number }>(path(id, '/triage'), { method: 'POST', body, idempotencyKey }),
  duplicate: (id: string, target: string, note: string, expectedVersion: number, idempotencyKey: string) =>
    apiRequest(path(id, '/duplicate'), {
      method: 'POST', body: { target_issue_id: target, note, expected_version: expectedVersion }, idempotencyKey,
    }),
  link: (id: string, target: string, type: Exclude<LinkType, 'DUPLICATE_OF'>, note?: string) =>
    apiRequest<{ link_id: string }>(path(id, '/links'), { method: 'POST', body: { target_issue_id: target, link_type: type, note } }),
  unlink: (id: string, link: string, reason: string) =>
    apiRequest(path(id, '/links/' + encodeURIComponent(link) + '/remove'), { method: 'POST', body: { reason } }),
  handlers: (id: string, signal?: AbortSignal) =>
    apiRequest<{ current: string; candidates: { id: string; name: string }[] }>(path(id, '/handler'), { signal }),
  changeHandler: (id: string, handler: string, reason: string, expectedVersion: number) =>
    apiRequest(path(id, '/handler'), { method: 'POST', body: { handler_id: handler, reason, expected_version: expectedVersion } }),
  setKnowledge: (id: string, enabled: boolean, expectedVersion: number) =>
    apiRequest(path(id, '/knowledge-setting'), { method: 'PUT', body: { enabled, expected_version: expectedVersion } }),
  decide: (id: string, decision: string, reason: string, expectedVersion: number) =>
    apiRequest<{ decision_id: string; row_version: number }>(path(id, '/decisions'), {
      method: 'POST', body: { decision, reason, expected_version: expectedVersion },
    }),
  close: (id: string, body: IssueClose, idempotencyKey: string) =>
    apiRequest<{ issue_id: string; row_version: number; job_id?: string }>(path(id, '/close'), { method: 'POST', body, idempotencyKey }),
  requestKnowledgeDraft: (id: string, title: string, applicability: string, expectedVersion: number, idempotencyKey: string) =>
    apiRequest<{ knowledgeId: string; versionId: string }>(path(id, '/knowledge-drafts'), {
      method: 'POST', body: { title, applicability, expected_version: expectedVersion }, idempotencyKey,
    }),
}
