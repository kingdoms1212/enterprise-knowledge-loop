// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useState } from 'react'
import { ApiError, apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Chip, LoadingState, Notice } from '../../../common/components/Feedback'
import { formatDateTime } from '../../../common/utils/dateTime'
import type { Session } from '../../session/api/sessionApi'
import type { IssueTask, TaskCommand } from '../api/collaborationApi'
import { useReceivedTasks, useRequestedTasks, useTaskRecords } from '../model/collaboration'
import { commandLabels, recordLabels, TaskRecordDialog, TaskRequestDialog, TaskTransitionDialog } from './IssueTaskDialogs'
import type { TaskRecordKind } from './IssueTaskDialogs'

const taskTypes: Record<string, string> = { CONSULT: '협의', WORK: '작업', REVIEW: '검토' }
const taskStatuses: Record<string, [string, 'warning' | 'primary' | 'success' | 'danger' | 'neutral']> = {
  REQUESTED: ['요청', 'warning'], ACCEPTED: ['수락', 'primary'], IN_PROGRESS: ['처리 중', 'primary'],
  COMPLETED: ['완료·회신', 'success'], RETURNED: ['반송', 'danger'], CANCELLED: ['취소', 'neutral'],
}
const entryKinds: Record<string, string> = { OPINION: '의견', ACTION: '조치', REFERENCE: '참고 자료' }
const entryValues: Record<string, string> = {
  SUPPORT: '찬성', OPPOSE: '반대', HOLD: '보류', PLANNED: '계획', IN_PROGRESS: '진행 중', DONE: '완료',
  CANCELLED: '취소', VIEWED: '열람', REFERENCED: '참고', APPLIED: '적용',
}

export function RequestedTasks({ session, issueId, closed }: { session: Session; issueId: string; closed: boolean }) {
  const query = useRequestedTasks(session, issueId)
  const [requesting, setRequesting] = useState(false)
  if (query.error instanceof ApiError && query.error.status === 404) return null
  return <section className="stack" aria-label="관련 부서 협업">
    <div className="row-between">
      <span className="card__meta">메인 부서가 관련 부서에 보낸 협업 요청과 회신</span>
      {query.data?.canRequest && query.data.departments.length > 0 &&
        <Button size="sm" onClick={() => setRequesting(true)}>협업 요청</Button>}
    </div>
    {query.isPending && <LoadingState label="보낸 협업 요청 조회 중" />}
    {query.isError && <Notice tone="danger">{apiErrorMessage(query.error)}</Notice>}
    {query.data?.items.length === 0 && <p className="card__meta">보낸 협업 요청이 없습니다.</p>}
    {query.data?.items.map((task) =>
      <TaskItem key={task.id} session={session} task={task} sent manage={query.data.canManage} closed={closed} />)}
    {query.data && requesting && <TaskRequestDialog session={session} issueId={issueId}
      departments={query.data.departments} onClose={() => setRequesting(false)} />}
  </section>
}

export function ReceivedTasks({ session, issueId }: { session: Session; issueId?: string }) {
  const query = useReceivedTasks(session)
  const tasks = query.data?.filter((task) => !issueId || task.issueId === issueId)
  return <section className="stack" aria-label="받은 협업 요청">
    {query.isPending && <LoadingState label="받은 협업 요청 조회 중" />}
    {query.isError && <Notice tone="danger">{apiErrorMessage(query.error)}</Notice>}
    {tasks?.length === 0 && <p className="card__meta">현재 소속으로 받은 협업 요청이 없습니다.</p>}
    {tasks?.map((task) => <TaskItem key={task.id} session={session} task={task} open />)}
  </section>
}

function TaskItem({ session, task, sent = false, manage = false, closed = false, open = false }: {
  session: Session; task: IssueTask; sent?: boolean; manage?: boolean; closed?: boolean; open?: boolean
}) {
  const [expanded, setExpanded] = useState(open)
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
  return <article className="inspector-item">
    <div className="row-between">
      <strong>{task.department} · {taskTypes[task.type] ?? task.type}</strong>
      <span className="row-inline"><Chip tone={taskStatuses[task.status]?.[1] ?? 'neutral'}>{taskStatuses[task.status]?.[0] ?? task.status}</Chip>
        {task.required && <Chip tone="neutral">필수</Chip>}</span>
    </div>
    <p className="log-card__text">{task.note}</p>
    {task.dueAt && <p className="card__meta">회신 기한 {formatDateTime(task.dueAt)}</p>}
    {task.completion && <p className="log-card__text">회신 {task.completion}</p>}
    {task.lastReason && <p className="log-card__text">사유 {task.lastReason}</p>}
    <div className="row-inline">
      <Button size="sm" variant="ghost" aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>{expanded ? '업무 기록 닫기' : '업무 기록 열기'}</Button>
      {expanded && actions.map((item) => <Button key={item} size="sm" variant={item === 'complete' ? 'primary' : 'secondary'}
        onClick={() => setCommand(item)}>{commandLabels[item]}</Button>)}
    </div>
    {expanded && <div className="inspector-item">
      {records.isPending && <LoadingState label="업무 기록 조회 중" />}
      {records.isError && <Notice tone="danger">{apiErrorMessage(records.error)}</Notice>}
      {records.data?.entries.length === 0 && <p className="card__meta">저장된 업무 기록이 없습니다.</p>}
      {records.data?.entries.map((entry) => <div key={entry.id}>
        <strong>{entryKinds[entry.kind]} · {entryValues[entry.value] ?? entry.value}</strong>
        <p className="log-card__text">{entry.text}</p>
      </div>)}
      {records.data?.canWrite && <div className="row-inline">
        <Button size="sm" onClick={() => setRecord('opinions')}>{recordLabels.opinions} 추가</Button>
        {records.data.canAddAction && <Button size="sm" onClick={() => setRecord('actions')}>{recordLabels.actions} 추가</Button>}
        <Button size="sm" onClick={() => setRecord('references')}>{recordLabels.references} 추가</Button>
      </div>}
    </div>}
    {command && <TaskTransitionDialog session={session} task={task} command={command} onClose={() => setCommand(null)} />}
    {record && <TaskRecordDialog session={session} taskId={task.id} kind={record} onClose={() => setRecord(null)} />}
  </article>
}
