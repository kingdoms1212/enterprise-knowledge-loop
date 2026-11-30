// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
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
