// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
import { useState } from 'react'
import type { FormEvent } from 'react'
import { useMutation } from '@tanstack/react-query'
import { apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Dialog } from '../../common/components/Dialog'
import { Chip, EmptyState, Notice } from '../../common/components/Feedback'
import { FormField, TextInput } from '../../common/components/Fields'
import { formatDateTime } from '../../common/utils/dateTime'
import { operationsCommand } from '../../features/operations/api/operationsApi'
import type { FeedbackCandidate } from '../../features/operations/api/operationsApi'

const rating: Record<string, string> = { HELPFUL: '도움됨', NOT_HELPFUL: '도움 안 됨' }

/**
 * Answer feedback a second person turns into an evaluation question. Questions are not stored with requests, so the
 * reviewer writes the question and the source titles; the item goes into a new DEV set version, never into HOLDOUT.
 */
export function FeedbackPromotion({ items, refresh }: { items: FeedbackCandidate[]; refresh: () => Promise<void> }) {
  const [target, setTarget] = useState<FeedbackCandidate | null>(null)
  const [done, setDone] = useState<string | null>(null)
  if (items.length === 0) return <EmptyState title="답변 피드백이 없습니다" description="사용자가 답변에 남긴 피드백이 여기에 모입니다." />
  return <>
    {done && <Notice tone="success">{done}</Notice>}
    <div className="table-scroll"><table className="ledger-table" aria-label="답변 피드백">
      <thead><tr><th scope="col">시각</th><th scope="col">작성자</th><th scope="col">평가</th><th scope="col">사유</th>
        <th scope="col">당시 결과</th><th scope="col" /></tr></thead>
      <tbody>{items.map((item) => <tr key={item.id}>
        <td>{formatDateTime(item.created_at)}</td>
        <td>{item.author}</td>
        <td><Chip>{rating[item.rating] ?? item.rating}</Chip></td>
        <td>{[item.reason_code, item.reason].filter(Boolean).join(' · ') || '-'}</td>
        <td>{item.request_status}{item.outcome_reason ? ' · ' + item.outcome_reason : ''}</td>
        <td>{item.promoted ? <Chip>평가 질문으로 등록됨</Chip>
          : <Button size="sm" onClick={() => { setDone(null); setTarget(item) }}>평가 질문으로</Button>}</td>
      </tr>)}</tbody>
    </table></div>
    {target && <PromoteDialog item={target} onClose={() => setTarget(null)} onDone={async (text) => {
      setTarget(null); setDone(text); await refresh()
    }} />}
  </>
}

function PromoteDialog({ item, onClose, onDone }: {
  item: FeedbackCandidate; onClose: () => void; onDone: (text: string) => Promise<void>
}) {
  const [error, setError] = useState<string | null>(null)
  const mutation = useMutation({ mutationFn: (body: object) => operationsCommand('/feedback/' + item.id + '/eval-items', body) })
  const titles = (value: FormDataEntryValue | null) => String(value ?? '').split(',').map((title) => title.trim()).filter(Boolean)
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    try {
      setError(null)
      const result = await mutation.mutateAsync({ question: String(form.get('question') ?? ''),
        expected: titles(form.get('expected')), forbidden: titles(form.get('forbidden')) }) as { version: number; items: number }
      await onDone('DEV v' + result.version + ' 묶음을 만들었습니다 (' + result.items + '문항). 관문 판정용 HOLDOUT 묶음은 바뀌지 않습니다.')
    } catch (failure) { setError(apiErrorMessage(failure)) }
  }
  return <Dialog open title="피드백을 평가 질문으로" onClose={() => { if (!mutation.isPending) onClose() }}>
    <form className="form-stack" onSubmit={(event) => void submit(event)}>
      <p className="board-row__meta">질문 원문은 저장하지 않으므로 검토자가 질문을 다시 적습니다. 질문은 피드백 작성자({item.author})의 권한으로 평가합니다.</p>
      <FormField id="promote-question" label="평가 질문" required>
        {(props) => <TextInput {...props} name="question" required maxLength={1000} />}
      </FormField>
      <FormField id="promote-expected" label="찾아야 하는 문서·지식 제목" hint="여러 개면 쉼표로 구분">
        {(props) => <TextInput {...props} name="expected" />}
      </FormField>
      <FormField id="promote-forbidden" label="나오면 안 되는 문서·지식 제목" hint="여러 개면 쉼표로 구분">
        {(props) => <TextInput {...props} name="forbidden" />}
      </FormField>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions"><Button onClick={onClose} disabled={mutation.isPending}>닫기</Button>
        <Button type="submit" variant="primary" busy={mutation.isPending}>등록</Button></div>
    </form>
  </Dialog>
}
