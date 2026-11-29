import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { LoadingState, Notice } from '../../../common/components/Feedback'
import { FormField, Select, Textarea } from '../../../common/components/Fields'
import styles from '../../../common/components/Workspace.module.css'
import type { Session } from '../../session/api/sessionApi'
import { workspaceKey } from '../../session/model/session'
import { caseApi } from '../api/caseApi'
import type { CaseDetail } from '../api/caseApi'
import { useCollaborationCommand } from '../model/collaboration'

export function CaseHandlerDialog({ session, detail, onClose, onDone }: {
  session: Session; detail: CaseDetail; onClose: () => void; onDone: () => void
}) {
  const caseId = detail.work.id
  const version = useRef(detail.rowVersion)
  const [error, setError] = useState('')
  const options = useQuery({ queryKey: [...workspaceKey(session), 'casework', 'handler', caseId],
    queryFn: ({ signal }) => caseApi.handlers(caseId, signal) })
  const mutation = useCollaborationCommand(session, ({ handler, reason }: { handler: string; reason: string }) =>
    caseApi.changeHandler(caseId, { handler_id: handler, reason, expected_version: version.current }))
  const candidates = options.data?.candidates.filter((person) => person.id !== options.data.current) ?? []
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = new FormData(event.currentTarget)
    const handler = String(fields.get('handler') ?? '')
    const reason = String(fields.get('reason') ?? '').trim()
    if (!handler || !reason) {
      setError('새 담당자와 변경 사유를 입력해 주세요.')
      return
    }
    try {
      setError('')
      await mutation.mutateAsync({ handler, reason })
      onDone()
    } catch (problem) {
      setError(apiErrorMessage(problem, '담당자 또는 Case 상태가 변경되었습니다. 다시 열어 주세요.'))
    }
  }
  return <Dialog open title="담당자 변경" onClose={() => { if (!mutation.isPending) onClose() }}>
    {options.isPending && <LoadingState label="담당자 후보 조회 중" />}
    {options.isError && <Notice tone="danger">{apiErrorMessage(options.error)}</Notice>}
    {options.data && candidates.length === 0 && <p>이 부서에서 지정할 수 있는 다른 담당자가 없습니다.</p>}
    <form className={styles.form} onSubmit={submit}>
      {candidates.length > 0 && <>
        <FormField id="case-handler" label="새 담당자" required>
          {(props) => <Select {...props} name="handler" required defaultValue="">
            <option value="" disabled>담당자 선택</option>
            {candidates.map((person) => <option key={person.id} value={person.id}>{person.name}</option>)}
          </Select>}
        </FormField>
        <FormField id="case-handler-reason" label="변경 사유" required>
          {(props) => <Textarea {...props} name="reason" required maxLength={2000} />}
        </FormField>
      </>}
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className={styles.formActions}><Button onClick={onClose} disabled={mutation.isPending}>닫기</Button>
        {candidates.length > 0 && <Button variant="primary" type="submit" busy={mutation.isPending}>담당자 저장</Button>}
      </div>
    </form>
  </Dialog>
}
