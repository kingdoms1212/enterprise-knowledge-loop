// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { Notice } from '../../../common/components/Feedback'
import { FormField, Select, Textarea, TextInput } from '../../../common/components/Fields'
import { uuidPattern } from '../../../common/utils/uuid'
import type { Session } from '../../session/api/sessionApi'
import { collaborationApi } from '../api/collaborationApi'
import type { IssueTask, IssueTasks, TaskCommand, TaskRequest } from '../api/collaborationApi'
import { useCollaborationCommand } from '../model/collaboration'

export const commandLabels: Record<TaskCommand, string> = {
  accept: '수락', start: '작업 시작', complete: '완료 회신', return: '돌려보내기', cancel: '요청 취소', request: '다시 요청',
}

export function TaskRequestDialog({ session, issueId, departments, onClose }: {
  session: Session; issueId: string; departments: IssueTasks['departments']; onClose: () => void
}) {
  const attempt = useRef<{ request: string; key: string } | null>(null)
  const [error, setError] = useState('')
  const mutation = useCollaborationCommand(session, (body: TaskRequest) => {
    const request = JSON.stringify(body)
    if (attempt.current?.request !== request) attempt.current = { request, key: crypto.randomUUID() }
    return collaborationApi.request(issueId, body, attempt.current.key)
  })
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    const note = String(values.get('note') ?? '').trim()
    const due = String(values.get('due') ?? '')
    if (!note) {
      setError('요청 내용을 입력해 주세요.')
      return
    }
    try {
      setError('')
      await mutation.mutateAsync({
        department_id: String(values.get('department')), task_type: String(values.get('type')),
        required: values.has('required'), request_note: note, due_at: due ? new Date(due).toISOString() : null,
      })
      onClose()
    } catch (problem) {
      setError(apiErrorMessage(problem, '동일한 협업 업무가 진행 중이거나 Case 상태가 변경되었습니다.'))
    }
  }
  return <Dialog open title="협업 요청" onClose={() => { if (!mutation.isPending) onClose() }}>
    <form className="form-stack" onSubmit={submit}>
      <FormField id="task-department" label="대상 부서" required>
        {(props) => <Select {...props} name="department" defaultValue="" required>
          <option value="" disabled>부서를 선택해 주세요.</option>
          {departments.map((department) => <option key={department.id} value={department.id}>{department.name}</option>)}
        </Select>}
      </FormField>
      <FormField id="task-type" label="업무 유형" required>
        {(props) => <Select {...props} name="type">
          <option value="CONSULT">협의</option><option value="WORK">작업</option><option value="REVIEW">검토</option>
        </Select>}
      </FormField>
      <FormField id="task-due" label="회신 기한">
        {(props) => <TextInput {...props} name="due" type="datetime-local" />}
      </FormField>
      <FormField id="task-note" label="요청 내용" hint="대상 부서에 함께 전달할 업무 내용을 적어 주세요." required>
        {(props) => <Textarea {...props} name="note" required maxLength={4000} />}
      </FormField>
      <label><input name="required" type="checkbox" defaultChecked /> 회신 또는 취소 후 Case 종결 가능</label>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions"><Button onClick={onClose} disabled={mutation.isPending}>닫기</Button>
        <Button variant="primary" type="submit" busy={mutation.isPending}>요청 보내기</Button></div>
    </form>
  </Dialog>
}

export function TaskTransitionDialog({ session, task, command, onClose }: {
  session: Session; task: IssueTask; command: TaskCommand; onClose: () => void
}) {
  const snapshot = useRef(task)
  const [error, setError] = useState('')
  const needsText = command === 'return' || command === 'cancel' || command === 'complete'
  const mutation = useCollaborationCommand(session, (text?: string) => collaborationApi.transition(snapshot.current, command, text))
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const text = String(new FormData(event.currentTarget).get('detail') ?? '').trim()
    if (needsText && !text) {
      setError('내용을 입력해 주세요.')
      return
    }
    try {
      setError('')
      await mutation.mutateAsync(text || undefined)
      onClose()
    } catch (problem) {
      setError(apiErrorMessage(problem, '협업 상태가 변경되었습니다. 창을 닫고 최신 상태를 확인해 주세요.'))
    }
  }
  return <Dialog open title={commandLabels[command]} onClose={() => { if (!mutation.isPending) onClose() }}>
    <form className="form-stack" onSubmit={submit}>
      <p>{task.department} · {task.note}</p>
      {needsText && <FormField id="task-command-text" label={command === 'complete' ? '회신 내용' : '사유'} required>
        {(props) => <Textarea {...props} name="detail" required maxLength={command === 'complete' ? 4000 : 2000} />}
      </FormField>}
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions"><Button onClick={onClose} disabled={mutation.isPending}>닫기</Button>
        <Button variant="primary" type="submit" busy={mutation.isPending}>{commandLabels[command]} 확인</Button></div>
    </form>
  </Dialog>
}

export const recordLabels = { opinions: '의견', actions: '조치', references: '참고 자료' }
export type TaskRecordKind = keyof typeof recordLabels

export function TaskRecordDialog({ session, taskId, kind, onClose }: {
  session: Session; taskId: string; kind: TaskRecordKind; onClose: () => void
}) {
  const [error, setError] = useState('')
  const [usage, setUsage] = useState('REFERENCED')
  const mutation = useCollaborationCommand(session, (body: unknown) => collaborationApi.addRecord(taskId, kind, body))
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    const text = String(values.get('text') ?? '').trim()
    const version = String(values.get('version') ?? '').trim()
    if (kind === 'references' && (!uuidPattern.test(version) || (usage === 'APPLIED' && !text))) {
      setError('게시 버전 ID와 적용 사유를 확인해 주세요.')
      return
    }
    if (kind !== 'references' && !text) {
      setError('내용을 입력해 주세요.')
      return
    }
    const referenceField = values.get('source') === 'document' ? 'document_version_id' : 'knowledge_version_id'
    const body = kind === 'references' ? { [referenceField]: version, usage_type: usage, reason: text || null }
      : kind === 'opinions' ? { stance: values.get('stance'), body: text } : { description: text }
    try {
      setError('')
      await mutation.mutateAsync(body)
      onClose()
    } catch (problem) {
      setError(apiErrorMessage(problem, '업무 상태가 변경되었거나 이미 기록된 자료입니다.'))
    }
  }
  return <Dialog open title={recordLabels[kind] + ' 기록'} onClose={() => { if (!mutation.isPending) onClose() }}>
    <form className="form-stack" onSubmit={submit}>
      {kind === 'opinions' && <FormField id="task-record-stance" label="의견">
        {(props) => <Select {...props} name="stance">
          <option value="SUPPORT">찬성</option><option value="OPPOSE">반대</option><option value="HOLD">보류</option>
        </Select>}
      </FormField>}
      {kind === 'references' && <>
        <FormField id="task-reference-source" label="자료 종류">
          {(props) => <Select {...props} name="source">
            <option value="knowledge">게시 지식</option><option value="document">게시 문서</option>
          </Select>}
        </FormField>
        <FormField id="task-reference-version" label="게시 버전 ID" required>
          {(props) => <TextInput {...props} name="version" required />}
        </FormField>
        <FormField id="task-reference-use" label="활용 방식">
          {(props) => <Select {...props} value={usage} onChange={(event) => setUsage(event.target.value)}>
            <option value="VIEWED">열람</option><option value="REFERENCED">참고</option><option value="APPLIED">적용</option>
          </Select>}
        </FormField>
      </>}
      <FormField id="task-record-text" label={kind === 'references' ? '활용 사유' : '내용'}
        required={kind !== 'references' || usage === 'APPLIED'}>
        {(props) => <Textarea {...props} name="text" required={kind !== 'references' || usage === 'APPLIED'}
          maxLength={kind === 'references' ? 2000 : 4000} />}
      </FormField>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions"><Button onClick={onClose} disabled={mutation.isPending}>닫기</Button>
        <Button variant="primary" type="submit" busy={mutation.isPending}>저장</Button></div>
    </form>
  </Dialog>
}
