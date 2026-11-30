import { apiRequest } from '../../../common/api/client'

export type KnowledgeCandidate = {
  id: string; signal: 'NO_EVIDENCE_REPEAT' | 'MULTI_DEPT' | 'IMPROVEMENT_FEEDBACK'
  issues: { id: string; title: string }[]; createdAt: string; rowVersion: number; canPromote: boolean
  /** IMPROVEMENT_FEEDBACK: published knowledge that several people marked as needing improvement. */
  knowledge: { knowledgeId: string; versionId: string; title: string; versionNumber: number; feedbackCount: number
    reasons: string[] } | null
}
export type PromoteResult = { issue_id: string | null; knowledge_id: string | null; version_id: string | null }
export type ReviewDue = {
  knowledgeId: string; versionId: string; title: string; versionNumber: number; reviewDueAt: string; rowVersion: number
}

export const knowledgeFollowUpApi = {
  candidates: (signal?: AbortSignal) => apiRequest<KnowledgeCandidate[]>('/knowledge-candidates', { signal }),
  promote: (candidate: KnowledgeCandidate, issueId: string | null) =>
    apiRequest<PromoteResult>('/knowledge-candidates/' + encodeURIComponent(candidate.id) + '/promote', {
      method: 'POST', body: { issue_id: issueId, expected_version: candidate.rowVersion },
    }),
  dismiss: (candidate: KnowledgeCandidate, reason: string) =>
    apiRequest('/knowledge-candidates/' + encodeURIComponent(candidate.id) + '/dismiss', {
      method: 'POST', body: { reason, expected_version: candidate.rowVersion },
    }),
  reviewDue: (signal?: AbortSignal) => apiRequest<ReviewDue[]>('/knowledge/review-due', { signal }),
  completeReview: (item: ReviewDue) =>
    apiRequest('/knowledge/' + encodeURIComponent(item.knowledgeId) + '/versions/' + encodeURIComponent(item.versionId)
      + '/review-complete', { method: 'POST', body: { expected_version: item.rowVersion } }),
}
