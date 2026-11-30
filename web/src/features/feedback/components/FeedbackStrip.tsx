// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { feedbackReasons, submitFeedback } from '../api/feedbackApi'
import type { FeedbackRating, FeedbackSubject, FeedbackTarget } from '../api/feedbackApi'

/**
 * "도움됨 / 도움 안 됨" strip of the design (08, 04, 07a). A negative answer asks for one reason code. For published
 * knowledge (KNOWLEDGE) the only choice is "보완 필요". Feedback is stored for people to review; it never changes the
 * answer, the issue or the knowledge by itself.
 */
export function FeedbackStrip({ target, subject, question }: { target: FeedbackTarget; subject: FeedbackSubject; question: string }) {
  const [negative, setNegative] = useState(false)
  const [done, setDone] = useState('')
  const improvement = target === 'KNOWLEDGE'
  const send = useMutation({
    mutationFn: (input: { rating: FeedbackRating; reason_code?: string }) => submitFeedback({ target, ...subject, ...input }),
    onSuccess: (result) => setDone(result.recorded ? '피드백을 남겼습니다. 담당자가 검토에 참고합니다.' : '이미 피드백을 남긴 항목입니다.'),
  })
  const negativeRating: FeedbackRating = improvement ? 'NEEDS_IMPROVEMENT' : 'NOT_HELPFUL'

  if (done) return <div className="feedback-strip" role="status"><span className="feedback-strip__text">{done}</span></div>
  return <div className="feedback-strip" aria-label={question}>
    <span className="feedback-strip__text">{negative ? (improvement ? '어떤 점을 보완해야 하나요?' : '어떤 점이 아쉬웠나요?') : question}</span>
    <div className="feedback-strip__btns">
      {!negative ? <>
        {!improvement && <Button size="sm" busy={send.isPending} onClick={() => send.mutate({ rating: 'HELPFUL' })}>도움됨</Button>}
        <Button size="sm" onClick={() => setNegative(true)}>{improvement ? '보완 필요' : '도움 안 됨'}</Button>
      </> : <>
        {feedbackReasons[target].map(([code, label]) => <Button key={code} size="sm" busy={send.isPending}
          onClick={() => send.mutate({ rating: negativeRating, reason_code: code })}>{label}</Button>)}
        <Button size="sm" variant="ghost" onClick={() => setNegative(false)}>취소</Button>
      </>}
    </div>
    {send.isError && <span className="feedback-strip__text" role="alert">{apiErrorMessage(send.error)}</span>}
  </div>
}
