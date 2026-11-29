import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Badge, Notice } from '../../../common/components/Feedback'
import { TextInput } from '../../../common/components/Fields'
import { formatDateTime } from '../../../common/utils/dateTime'
import type { Session } from '../../session/api/sessionApi'
import { workspaceKey } from '../../session/model/session'
import { knowledgeFollowUpApi } from '../api/knowledgeFollowUpApi'
import type { KnowledgeCandidate } from '../api/knowledgeFollowUpApi'

const signals: Record<KnowledgeCandidate['signal'], string> = {
  NO_EVIDENCE_REPEAT: '근거 없는 유사 문의 반복',
  MULTI_DEPT: '관련 부서 협업 후 지식화 없이 종결',
  IMPROVEMENT_FEEDBACK: '보완 피드백 반복',
}

/** Knowledge candidates and review-due knowledge for the current assignment (design 4.4.1). */
export function KnowledgeFollowUps({ session }: { session: Session }) {
  const client = useQueryClient()
  const navigate = useNavigate()
  const scope = [...workspaceKey(session), 'knowledge-follow-ups']
  const candidates = useQuery({ queryKey: [...scope, 'candidates'], queryFn: ({ signal }) => knowledgeFollowUpApi.candidates(signal) })
  const due = useQuery({ queryKey: [...scope, 'review-due'], queryFn: ({ signal }) => knowledgeFollowUpApi.reviewDue(signal) })
  const refresh = () => client.invalidateQueries({ queryKey: scope })
  const promote = useMutation({
    mutationFn: ({ candidate, caseId }: { candidate: KnowledgeCandidate; caseId: string }) =>
      knowledgeFollowUpApi.promote(candidate, caseId),
    onSuccess: (_, { caseId }) => { void refresh(); navigate('/cases?case=' + encodeURIComponent(caseId)) },
  })
  const [reasons, setReasons] = useState<Record<string, string>>({})
  const dismiss = useMutation({
    mutationFn: ({ candidate, reason }: { candidate: KnowledgeCandidate; reason: string }) =>
      knowledgeFollowUpApi.dismiss(candidate, reason),
    onSuccess: () => refresh(),
  })
  const review = useMutation({ mutationFn: knowledgeFollowUpApi.completeReview, onSuccess: () => refresh() })
  const error = promote.error ?? dismiss.error ?? review.error

  return <>
    <section aria-labelledby="knowledge-candidates">
      <h3 id="knowledge-candidates">지식화 후보</h3>
      {!candidates.data?.length ? <p>지금 확인할 후보가 없습니다.</p> : <ul>
        {candidates.data.map((candidate) => <li key={candidate.id}>
          <Badge tone="ai">{signals[candidate.signal]}</Badge>
          <strong>{candidate.cases[0]?.title}</strong>
          {candidate.cases.length > 1 && <small> 외 유사 {candidate.cases.length - 1}건</small>}
          {candidate.canPromote && <Button busy={promote.isPending}
            onClick={() => promote.mutate({ candidate, caseId: candidate.cases[0].id })}>대표 Case로 지식화</Button>}
          <TextInput aria-label={(candidate.cases[0]?.title ?? '후보') + ' 제외 사유'} placeholder="제외 사유"
            value={reasons[candidate.id] ?? ''} onChange={(event) => setReasons({ ...reasons, [candidate.id]: event.target.value })} />
          <Button busy={dismiss.isPending} disabled={!(reasons[candidate.id] ?? '').trim()}
            onClick={() => dismiss.mutate({ candidate, reason: reasons[candidate.id].trim() })}>후보 제외</Button>
        </li>)}
      </ul>}
    </section>
    <section aria-labelledby="knowledge-review-due">
      <h3 id="knowledge-review-due">재검토 기한</h3>
      {!due.data?.length ? <p>재검토 기한이 된 지식이 없습니다.</p> : <ul>
        {due.data.map((item) => <li key={item.versionId}>
          <strong>{item.title} v{item.versionNumber}</strong> <small>{formatDateTime(item.reviewDueAt)}</small>
          <Button busy={review.isPending} onClick={() => review.mutate(item)}>재검토 완료(새 기한)</Button>
        </li>)}
      </ul>}
    </section>
    {error && <Notice tone="danger" announce>{apiErrorMessage(error)}</Notice>}
  </>
}
