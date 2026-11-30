// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Chip, EmptyState, Notice } from '../../../common/components/Feedback'
import { formatDateTime } from '../../../common/utils/dateTime'
import type { Session } from '../../session/api/sessionApi'
import { workspaceKey } from '../../session/model/session'
import { knowledgeFollowUpApi } from '../api/knowledgeFollowUpApi'
import type { KnowledgeCandidate } from '../api/knowledgeFollowUpApi'

const signals: Record<KnowledgeCandidate['signal'], string> = {
  NO_EVIDENCE_REPEAT: '근거 없는 반복 문의',
  MULTI_DEPT: '협업 후 지식화 없이 종결',
  IMPROVEMENT_FEEDBACK: '보완 필요 피드백 반복',
}
const reasonLabels: Record<string, string> = {
  OUTDATED: '최신 절차가 아님', MISSING_INFO: '빠진 내용', CONDITION_MISMATCH: '적용 조건이 다름', WRONG_SOURCE: '근거가 맞지 않음',
}

/** "지식화 후보 · 재검토 기한" board card of 내 업무 (design 02-work, design 4.4.1). */
export function KnowledgeFollowUps({ session }: { session: Session }) {
  const client = useQueryClient()
  const navigate = useNavigate()
  const scope = [...workspaceKey(session), 'knowledge-follow-ups']
  const candidates = useQuery({ queryKey: [...scope, 'candidates'], queryFn: ({ signal }) => knowledgeFollowUpApi.candidates(signal) })
  const due = useQuery({ queryKey: [...scope, 'review-due'], queryFn: ({ signal }) => knowledgeFollowUpApi.reviewDue(signal) })
  const refresh = () => client.invalidateQueries({ queryKey: scope })
  const promote = useMutation({
    mutationFn: ({ candidate, issue }: { candidate: KnowledgeCandidate; issue: string | null }) =>
      knowledgeFollowUpApi.promote(candidate, issue),
    onSuccess: (result) => {
      void refresh()
      navigate(result.version_id ? '/knowledge?version=' + encodeURIComponent(result.version_id)
        : '/issues/' + encodeURIComponent(result.issue_id ?? ''))
    },
  })
  const [reasons, setReasons] = useState<Record<string, string>>({})
  const dismiss = useMutation({
    mutationFn: ({ candidate, reason }: { candidate: KnowledgeCandidate; reason: string }) =>
      knowledgeFollowUpApi.dismiss(candidate, reason),
    onSuccess: () => refresh(),
  })
  const review = useMutation({ mutationFn: knowledgeFollowUpApi.completeReview, onSuccess: () => refresh() })
  const error = promote.error ?? dismiss.error ?? review.error
  const empty = !candidates.data?.length && !due.data?.length

  return <section className="card" aria-labelledby="work-follow-ups">
    <div className="card__head"><h2 id="work-follow-ups" className="card__title">지식화 후보 · 재검토 기한</h2></div>
    {empty ? <EmptyState title="지금 확인할 항목이 없습니다." description="반복 문의나 재검토 기한이 생기면 표시됩니다." />
      : <ul className="board-list">
        {candidates.data?.map((candidate) => <li key={candidate.id} className="board-row">
          <div className="board-row__top">
            <Chip tone="neutral">지식화 후보</Chip>
            <span className="card__meta">{signals[candidate.signal]}</span>
          </div>
          {candidate.knowledge ? <>
            <span className="board-row__title">{candidate.knowledge.title} v{candidate.knowledge.versionNumber}</span>
            <span className="board-row__meta">{candidate.knowledge.feedbackCount}명이 보완 필요로 표시
              {candidate.knowledge.reasons.length > 0 && ' · ' + candidate.knowledge.reasons.map((code) => reasonLabels[code] ?? code).join(', ')}</span>
          </> : <>
            <span className="board-row__title">{candidate.issues[0]?.title}</span>
            <span className="board-row__meta">{candidate.issues.length > 1 ? '유사 ' + candidate.issues.length + '건 · ' : ''}
              종결 시 지식으로 남기기 권장</span>
          </>}
          <div className="row-inline">
            {candidate.canPromote && <Button size="sm" busy={promote.isPending}
              onClick={() => promote.mutate({ candidate, issue: candidate.knowledge ? null : candidate.issues[0].id })}>
              {candidate.knowledge ? '개정 초안 만들기' : '대표 이슈로 지식화'}</Button>}
            <label className="sr-only" htmlFor={'dismiss-' + candidate.id}>후보 제외 사유</label>
            <input id={'dismiss-' + candidate.id} className="text-input" placeholder="제외 사유"
              value={reasons[candidate.id] ?? ''} onChange={(event) => setReasons({ ...reasons, [candidate.id]: event.target.value })} />
            <Button size="sm" variant="ghost" busy={dismiss.isPending} disabled={!(reasons[candidate.id] ?? '').trim()}
              onClick={() => dismiss.mutate({ candidate, reason: reasons[candidate.id].trim() })}>후보 제외</Button>
          </div>
        </li>)}
        {due.data?.map((item) => <li key={item.versionId} className="board-row">
          <div className="board-row__top"><Chip tone="warning">재검토 기한</Chip></div>
          <span className="board-row__title">{item.title} v{item.versionNumber}</span>
          <span className="board-row__meta">기한 {formatDateTime(item.reviewDueAt)}</span>
          <div><Button size="sm" busy={review.isPending} onClick={() => review.mutate(item)}>재검토 완료(새 기한)</Button></div>
        </li>)}
      </ul>}
    {error && <div className="card__body"><Notice tone="danger" announce>{apiErrorMessage(error)}</Notice></div>}
  </section>
}
