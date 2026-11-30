// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
import { apiRequest } from '../../../common/api/client'

/** ANSWER: own query answer · CLASSIFICATION: AI proposal of an issue · KNOWLEDGE_DRAFT: AI draft · KNOWLEDGE: published. */
export type FeedbackTarget = 'ANSWER' | 'CLASSIFICATION' | 'KNOWLEDGE_DRAFT' | 'KNOWLEDGE'
export type FeedbackSubject = { rag_request_id?: string; issue_id?: string; knowledge_version_id?: string }
export type FeedbackRating = 'HELPFUL' | 'NOT_HELPFUL' | 'NEEDS_IMPROVEMENT'

export const feedbackReasons: Record<FeedbackTarget, [string, string][]> = {
  ANSWER: [['MISSING_SOURCE', '근거가 부족함'], ['OUTDATED', '최신 절차가 아님'], ['CONDITION_MISMATCH', '적용 조건이 다름'],
    ['WRONG_SOURCE', '근거가 맞지 않음']],
  CLASSIFICATION: [['WRONG_CATEGORY', '유형이 다름'], ['WRONG_URGENCY', '긴급도가 다름'], ['WRONG_DEPARTMENT', '부서가 다름']],
  KNOWLEDGE_DRAFT: [['MISSING_INFO', '빠진 내용이 있음'], ['WRONG_SOURCE', '근거가 맞지 않음'], ['HALLUCINATION', '없는 내용이 들어감'],
    ['CONDITION_MISMATCH', '적용 조건이 다름']],
  KNOWLEDGE: [['OUTDATED', '최신 절차가 아님'], ['MISSING_INFO', '빠진 내용이 있음'], ['CONDITION_MISMATCH', '적용 조건이 다름'],
    ['WRONG_SOURCE', '근거가 맞지 않음']],
}

export function submitFeedback(body: FeedbackSubject & { target: FeedbackTarget; rating: FeedbackRating; reason_code?: string;
  reason?: string }) {
  return apiRequest<{ feedback_id: string; recorded: boolean }>('/feedback', { method: 'POST', body })
}
