import { useState } from 'react'
import { ApiError, apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { LoadingState, Notice } from '../../../common/components/Feedback'
import styles from '../../../common/components/Workspace.module.css'
import { formatDateTime } from '../../../common/utils/dateTime'
import type { Session } from '../../session/api/sessionApi'
import type { CaseTask, TaskCommand } from '../api/collaborationApi'
import { useReceivedTasks, useRequestedTasks, useTaskRecords } from '../model/collaboration'
import { commandLabels, recordLabels, TaskRecordDialog, TaskRequestDialog, TaskTransitionDialog } from './CaseTaskDialogs'
import type { TaskRecordKind } from './CaseTaskDialogs'

const taskTypes: Record<string, string> = { CONSULT: '협의', WORK: '작업', REVIEW: '검토' }
const taskStatuses: Record<string, string> = {
  REQUESTED: '요청됨', ACCEPTED: '수락됨', IN_PROGRESS: '작업 중', COMPLETED: '회신 완료', RETURNED: '반송됨', CANCELLED: '취소됨',
}
const entryKinds: Record<string, string> = { OPINION: '의견', ACTION: '조치', REFERENCE: '참고 자료' }
const entryValues: Record<string, string> = {
  SUPPORT: '찬성', OPPOSE: '반대', HOLD: '보류', PLANNED: '계획', IN_PROGRESS: '진행 중', DONE: '완료',
  CANCELLED: '취소', VIEWED: '열람', REFERENCED: '참고', APPLIED: '적용',
}

export function RequestedTasks({ session, caseId, closed }: { session: Session; caseId: string; closed: boolean }) {
  const query = useRequestedTasks(session, caseId)
  const [requesting, setRequesting] = useState(false)
  if (query.error instanceof ApiError && query.error.status === 404) return null
  return <section className={styles.section} aria-label="보낸 협업 요청">
    <div className={styles.row}>
      <h3>보낸 협업 요청</h3>
      {query.data?.canRequest && query.data.departments.length > 0 &&
        <Button onClick={() => setRequesting(true)}>협업 요청</Button>}
    </div>
    {query.isPending && <LoadingState label="보낸 협업 요청 조회 중" />}
    {query.isError && <Notice tone="danger">{apiErrorMessage(query.error)}</Notice>}
    {query.data?.items.length === 0 && <p className={styles.intro}>보낸 협업 요청이 없습니다.</p>}
    {query.data?.items.map((task) =>
      <TaskItem key={task.id} session={session} task={task} sent manage={query.data.canManage} closed={closed} />)}
    {query.data && requesting && <TaskRequestDialog session={session} caseId={caseId}
      departments={query.data.departments} onClose={() => setRequesting(false)} />}
  </section>
}

export function ReceivedTasks({ session }: { session: Session }) {
  const query = useReceivedTasks(session)
  return <section className={styles.panel} aria-label="받은 협업 요청">
    <h2 className={styles.panelHeading}>받은 협업 요청</h2>
    <div className={styles.body}>
      {query.isPending && <LoadingState label="받은 협업 요청 조회 중" />}
      {query.isError && <Notice tone="danger">{apiErrorMessage(query.error)}</Notice>}
      {query.data?.length === 0 && <p className={styles.intro}>현재 소속으로 받은 협업 요청이 없습니다.</p>}
      {query.data?.map((task) => <TaskItem key={task.id} session={session} task={task} />)}
    </div>
  </section>
}

function TaskItem({ session, task, sent = false, manage = false, closed = false }: {
  session: Session; task: CaseTask; sent?: boolean; manage?: boolean; closed?: boolean
}) {
  const [expanded, setExpanded] = useState(false)
  const [command, setCommand] = useState<TaskCommand | null>(null)
  const [record, setRecord] = useState<TaskRecordKind | null>(null)
  const records = useTaskRecords(session, task.id, expanded)
  const actions: TaskCommand[] = []
  if (manage && !['COMPLETED', 'CANCELLED'].includes(task.status)) {
    if (task.status === 'RETURNED' && !closed) actions.push('request')
    actions.push('cancel')
  }
  if (!sent && records.data?.canRespond) {
    if (task.status === 'REQUESTED') actions.push('accept', 'return')
    if (task.status === 'ACCEPTED') actions.push('start', 'return')
    if (task.status === 'IN_PROGRESS') actions.push('complete', 'return')
  }
  return <article className={styles.section}>
    <div className={styles.row}>
      <strong>{task.department} · {taskTypes[task.type] ?? task.type}</strong>
      <span>{taskStatuses[task.status] ?? task.status}{task.required ? ' · 필수' : ''}</span>
    </div>
    <p className={styles.text}>{task.note}</p>
    {task.dueAt && <p className={styles.intro}>회신 기한 {formatDateTime(task.dueAt)}</p>}
    {task.completion && <p className={styles.text}>회신 {task.completion}</p>}
    {task.lastReason && <p className={styles.text}>사유 {task.lastReason}</p>}
    <div className={styles.actions}>
      <Button aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>{expanded ? '업무 기록 닫기' : '업무 기록 열기'}</Button>
      {expanded && actions.map((item) => <Button key={item} onClick={() => setCommand(item)}>{commandLabels[item]}</Button>)}
    </div>
    {expanded && <div className={styles.section}>
      {records.isPending && <LoadingState label="업무 기록 조회 중" />}
      {records.isError && <Notice tone="danger">{apiErrorMessage(records.error)}</Notice>}
      {records.data?.entries.length === 0 && <p className={styles.intro}>저장된 업무 기록이 없습니다.</p>}
      {records.data?.entries.map((entry) => <div key={entry.id}>
        <strong>{entryKinds[entry.kind]} · {entryValues[entry.value] ?? entry.value}</strong>
        <p className={styles.text}>{entry.text}</p>
      </div>)}
      {records.data?.canWrite && <div className={styles.actions}>
        <Button onClick={() => setRecord('opinions')}>{recordLabels.opinions} 추가</Button>
        {records.data.canAddAction && <Button onClick={() => setRecord('actions')}>{recordLabels.actions} 추가</Button>}
        <Button onClick={() => setRecord('references')}>{recordLabels.references} 추가</Button>
      </div>}
    </div>}
    {command && <TaskTransitionDialog session={session} task={task} command={command} onClose={() => setCommand(null)} />}
    {record && <TaskRecordDialog session={session} taskId={task.id} kind={record} onClose={() => setRecord(null)} />}
  </article>
}
