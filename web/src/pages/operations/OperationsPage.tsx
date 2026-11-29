import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError, apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Dialog } from '../../common/components/Dialog'
import { LoadingState, Notice } from '../../common/components/Feedback'
import { FormField, Select, Textarea, TextInput } from '../../common/components/Fields'
import styles from '../../common/components/Workspace.module.css'
import { formatDateTime, localDateTime } from '../../common/utils/dateTime'
import { operationsApi, operationsCommand } from '../../features/operations/api/operationsApi'
import type { EmergencyAccess, NoReaderItem, PipelineDashboard, Succession, SuccessionDashboard } from '../../features/operations/api/operationsApi'
import { useSession, workspaceKey } from '../../features/session/model/session'
import type { Session } from '../../features/session/api/sessionApi'

type Confirm = { title: string; path: string; body: Record<string, unknown>; reasonKey?: string }

function visible(error: unknown) { return !(error instanceof ApiError && error.status === 403) }
function errorText(error: unknown) {
  return apiErrorMessage(error, '현재 상태에서 적용할 수 없습니다. 권한, 승인과 최신 상태를 확인해 주세요.')
}

export function OperationsPage() {
  const session = useSession().data
  return session ? <Workspace session={session} /> : null
}

function Workspace({ session }: { session: Session }) {
  const queryKey = [...workspaceKey(session), 'operations']
  const client = useQueryClient()
  const jobs = useQuery({ queryKey: [...queryKey, 'jobs'], queryFn: ({ signal }) => operationsApi.jobs(signal), retry: false })
  const policies = useQuery({ queryKey: [...queryKey, 'policies'], queryFn: ({ signal }) => operationsApi.policies(signal), retry: false })
  const succession = useQuery({ queryKey: [...queryKey, 'succession'], queryFn: ({ signal }) => operationsApi.succession(signal), retry: false })
  const pipelines = useQuery({ queryKey: [...queryKey, 'pipelines'], queryFn: ({ signal }) => operationsApi.pipelines(signal), retry: false })
  const emergency = useQuery({ queryKey: [...queryKey, 'emergency'], queryFn: ({ signal }) => operationsApi.emergency(signal), retry: false })
  const noReaders = useQuery({ queryKey: [...queryKey, 'no-readers'], queryFn: ({ signal }) => operationsApi.noReaders(signal), retry: false })
  const [confirm, setConfirm] = useState<Confirm | null>(null)
  const [message, setMessage] = useState('')
  const refresh = async () => {
    await client.invalidateQueries({ queryKey: workspaceKey(session) })
    setMessage('처리 결과를 갱신했습니다.')
  }
  const queries = [jobs, policies, succession, pipelines]

  return <div className={styles.page}>
    <header className={styles.heading}><h1>운영 관리</h1><Button onClick={() => void refresh()}>다시 조회</Button></header>
    {queries.every((query) => query.isPending) && <LoadingState label="운영 정보 조회 중" />}
    {queries.every((query) => query.isError && !visible(query.error)) && <Notice>현재 소속에서 사용할 수 있는 운영 기능이 없습니다.</Notice>}
    {queries.map((query, index) => query.isError && visible(query.error)
      ? <Notice key={index} tone="danger">{errorText(query.error)}</Notice> : null)}
    {message && <Notice tone="success" announce>{message}</Notice>}
    {jobs.data && <>
      {jobs.data.canRetry && <section className={styles.panel}>
        <h2 className={styles.panelHeading}>처리 작업</h2>
        <div className={styles.body}>
          {!jobs.data.jobs.length && <p>조회할 수 있는 작업이 없습니다.</p>}
          {jobs.data.jobs.map((job) => <div key={job.id} className={styles.row}>
            <div className={styles.text}><strong>{job.event} · {job.state}</strong>
              <p>{job.id} · 시도 {job.attempts}회{job.error && ' · ' + job.error}</p>
            </div>
            {job.state === 'FAILED' && ['ParseRequested', 'IndexRequested', 'KnowledgeIndexRequested', 'PipelineDocumentReindex', 'PipelineKnowledgeReindex', 'VoiceIntakeRequested'].includes(job.event)
              && job.error !== 'VOICE_REVIEW_REQUIRED' && <Button onClick={() => setConfirm({
                title: '실패 작업 재처리', path: '/jobs/' + job.id + '/retry', body: {},
              })}>재처리</Button>}
          </div>)}
        </div>
      </section>}
      <section className={styles.panel}>
        <h2 className={styles.panelHeading}>배포 현황</h2>
        <div className={styles.body}>
          {!jobs.data.distributions.length && <p>조회할 수 있는 배포가 없습니다.</p>}
          {jobs.data.distributions.map((row) => <div className={styles.row} key={row.id}>
            <div className={styles.text}><strong>{row.state} · {row.trigger}</strong>
              <p>{row.id} · 전달 {row.delivered} · 실패 {row.failed} · 확인 {row.acknowledged}</p>
            </div>
            {['FAILED', 'PARTIAL_FAILED'].includes(row.state) && <Button onClick={() => setConfirm({
              title: '배포 실패 건 재전달', path: '/distributions/' + row.id + '/redeliver', body: {},
            })}>재전달</Button>}
          </div>)}
        </div>
      </section>
    </>}
    {policies.data && <section className={styles.panel}>
      <h2 className={styles.panelHeading}>권한 변경 승인</h2>
      <div className={styles.body}>
        {!policies.data.length && <p>권한 변경 요청이 없습니다.</p>}
        {policies.data.map((request) => <article className={styles.section} key={request.id}>
          <strong>{request.type} · {request.state}</strong><p className={styles.text}>{request.resourceId} · {request.reason}</p>
          {request.edit && <ul>
            {request.edit.detach && <li>상속 해제</li>}
            {request.edit.add?.map((rule, index) => <li className={styles.text} key={'add' + index}>추가 {rule.principalId} · {rule.action} · {rule.effect}</li>)}
            {request.edit.remove?.map((rule, index) => <li className={styles.text} key={'remove' + index}>삭제 {rule.principalId} · {rule.action} · {rule.effect}</li>)}
          </ul>}
          {request.move && <p className={styles.text}>대상 폴더 {request.move.target_folder_id ?? '최상위'}</p>}
          {request.state === 'PENDING' && <div className={styles.actions}>
            {[['APPROVE', '승인'], ['REJECT', '반려']].map(([decision, label]) => <Button key={decision} onClick={() => setConfirm({
              title: '권한 변경 ' + label, path: '/policy-change-requests/' + request.id + '/decision',
              body: { decision, expected_version: request.version },
            })}>{label}</Button>)}
          </div>}
        </article>)}
      </div>
    </section>}
    {!!noReaders.data?.length && <NoReaders value={noReaders.data} confirm={setConfirm} />}
    {!!emergency.data?.length && <EmergencyRequests value={emergency.data} confirm={setConfirm} />}
    {succession.data && <Successions session={session} value={succession.data} confirm={setConfirm} refresh={refresh} />}
    {pipelines.data && <Pipelines value={pipelines.data} confirm={setConfirm} />}
    {confirm && <ConfirmOperation value={confirm} onClose={() => setConfirm(null)} onDone={async () => {
      setConfirm(null)
      await refresh()
    }} />}
  </div>
}

const resolutions = [['SUCCESSION', '승계 적용 기록'], ['POLICY_CHANGE', '권한 재설정 기록'], ['RETIRED', '폐기 기록']] as const

function NoReaders({ value, confirm }: { value: NoReaderItem[]; confirm: (value: Confirm) => void }) {
  return <section className={styles.panel}>
    <h2 className={styles.panelHeading}>볼 수 있는 사람이 없는 자료</h2>
    <div className={styles.body}>
      <p>관리 정보만 보입니다. 승계·권한 재설정·폐기를 적용한 뒤 처리 결과를 기록하고, 본문 확인이 꼭 필요하면 긴급 열람을 신청합니다.</p>
      {value.map((item) => <article className={styles.section} key={item.id}>
        <strong>{item.title ?? item.resourceType + ' ' + item.resourceId}</strong>
        <p className={styles.text}>소유 부서 {item.ownerDepartment ?? '-'} · 등급 {item.classification ?? '-'} · {item.detectedBy} · {formatDateTime(item.detectedAt)}</p>
        <div className={styles.actions}>
          {resolutions.map(([resolution, label]) => <Button key={resolution} onClick={() => confirm({
            title: label, path: '/admin/no-reader-items/' + item.id + '/resolve', body: { resolution }, reasonKey: 'note',
          })}>{label}</Button>)}
          {item.canRequestEmergency && <Button onClick={() => confirm({
            title: '긴급 열람 신청(4시간, 보기만 가능)', path: '/emergency-access-requests',
            body: { resource_id: item.resourceId, minutes: 240 },
          })}>긴급 열람 신청</Button>}
        </div>
      </article>)}
    </div>
  </section>
}

const emergencyStates: Record<string, string> = {
  REQUESTED: '승인 대기', APPROVED: '열람 중', REJECTED: '반려', REVOKED: '회수', CANCELLED: '취소',
}

function EmergencyRequests({ value, confirm }: { value: EmergencyAccess[]; confirm: (value: Confirm) => void }) {
  return <section className={styles.panel}>
    <h2 className={styles.panelHeading}>긴급 열람</h2>
    <div className={styles.body}>
      <p>승인되면 만료 시각까지 그 자료를 직접 열어 보기만 할 수 있습니다. 검색·AI 답변 근거·다운로드에는 쓰이지 않고 열 때마다 기록됩니다.</p>
      {value.map((item) => <article className={styles.section} key={item.id}>
        <strong>{item.expired ? '만료' : emergencyStates[item.state] ?? item.state} · {item.requester}</strong>
        <p className={styles.text}>{item.resourceType} {item.resourceId} · 소유 부서 {item.ownerDepartment ?? '-'} · 등급 {item.classification ?? '-'}</p>
        <p className={styles.text}>사유 {item.reason} · {item.minutes}분{item.expiresAt && ' · 만료 ' + formatDateTime(item.expiresAt)}</p>
        <div className={styles.actions}>
          {item.canDecide && [['APPROVE', '승인'], ['REJECT', '반려']].map(([decision, label]) => <Button key={decision} onClick={() => confirm({
            title: '긴급 열람 ' + label, path: '/emergency-access-requests/' + item.id + '/decision',
            body: { decision, expected_version: item.rowVersion },
          })}>{label}</Button>)}
          {item.canRevoke && <Button onClick={() => confirm({
            title: '긴급 열람 회수', path: '/emergency-access-requests/' + item.id + '/revoke', body: { expected_version: item.rowVersion },
          })}>회수</Button>}
          {item.canCancel && <Button onClick={() => confirm({
            title: '긴급 열람 신청 취소', path: '/emergency-access-requests/' + item.id + '/cancel', body: { expected_version: item.rowVersion },
          })}>신청 취소</Button>}
        </div>
      </article>)}
    </div>
  </section>
}

function ConfirmOperation({ value, onClose, onDone }: { value: Confirm; onClose: () => void; onDone: () => Promise<void> }) {
  const [error, setError] = useState('')
  const key = useRef<{ reason: string; value: string } | null>(null)
  const mutation = useMutation({ mutationFn: (reason: string) => {
    if (key.current?.reason !== reason) key.current = { reason, value: crypto.randomUUID() }
    return operationsCommand(value.path, { ...value.body, [value.reasonKey ?? 'reason']: reason }, key.current.value)
  } })
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const reason = String(new FormData(event.currentTarget).get('reason') ?? '').trim()
    if (!reason) { setError('사유를 입력해 주세요.'); return }
    try { setError(''); await mutation.mutateAsync(reason); await onDone() }
    catch (problem) { setError(errorText(problem)) }
  }
  return <Dialog open title={value.title} onClose={() => { if (!mutation.isPending) onClose() }}>
    <form className={styles.form} onSubmit={(event) => void submit(event)}>
      <FormField id="operation-reason" label="사유" required>
        {(props) => <Textarea {...props} name="reason" required maxLength={1000} />}
      </FormField>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className={styles.formActions}><Button onClick={onClose} disabled={mutation.isPending}>닫기</Button>
        <Button type="submit" variant="primary" busy={mutation.isPending}>확인</Button></div>
    </form>
  </Dialog>
}

function Successions({ session, value, confirm, refresh }: {
  session: Session; value: SuccessionDashboard; confirm: (value: Confirm) => void; refresh: () => Promise<void>
}) {
  const [selected, select] = useState('')
  const [error, setError] = useState('')
  const [creating, setCreating] = useState(false)
  const key = useRef<{ signature: string; value: string } | null>(null)
  const entries = useQuery({ queryKey: [...workspaceKey(session), 'operations', 'succession-items', selected],
    queryFn: ({ signal }) => operationsApi.items(selected, signal), enabled: Boolean(selected), retry: false })
  const name = (id: string) => value.departments.find((item) => item.id === id)?.name ?? id
  const move = (event: Succession, command: string, title: string, kind?: string) => confirm({
    title, path: '/org-change-events/' + event.id + '/' + command,
    body: { expected_version: event.version, ...(kind ? { approval_kind: kind } : {}) },
    ...(kind ? { reasonKey: 'comment' } : {}),
  })

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = new FormData(event.currentTarget)
    try {
      setCreating(true); setError('')
      const body = { from_department_id: fields.get('source'), to_department_id: fields.get('successor'),
        effective_at: new Date(String(fields.get('effective'))).toISOString() }
      const signature = JSON.stringify(body)
      if (key.current?.signature !== signature) key.current = { signature, value: crypto.randomUUID() }
      await operationsCommand('/org-change-events', body, key.current.value)
      await refresh()
    } catch (problem) { setError(errorText(problem)) }
    finally { setCreating(false) }
  }

  return <section className={styles.panel}>
    <h2 className={styles.panelHeading}>폐지 부서 승계</h2>
    <div className={styles.body}>
      {value.canManage && <form className={styles.form} onSubmit={(event) => void submit(event)}>
        {([['source', '폐지 부서'], ['successor', '승계 부서']] as const).map(([id, label]) =>
          <FormField key={id} id={'succession-' + id} label={label} required>
            {(props) => <Select {...props} name={id} required defaultValue="">
              <option value="" disabled>부서 선택</option>
              {value.departments.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
            </Select>}
          </FormField>)}
        <FormField id="succession-date" label="적용 시각" required>
          {(props) => <TextInput {...props} name="effective" type="datetime-local" defaultValue={localDateTime()} required />}
        </FormField>
        <div><Button type="submit" busy={creating}>승계 요청 등록</Button></div>
        {error && <Notice tone="danger" announce>{error}</Notice>}
      </form>}
      {value.events.map((event) => <article key={event.id} className={styles.section}>
        <strong className={styles.text}>{name(event.source)} → {name(event.successor)} · {event.state}</strong>
        <p>{formatDateTime(event.effectiveAt)}{event.resources != null && ' · 관리 대상 ' + event.resources + '건 · 제한 검토 ' + event.highClass + '건'}</p>
        <div className={styles.actions}>
          {event.state === 'DRAFT' && value.canManage && <Button onClick={() => move(event, 'preview', '승계 영향 미리보기')}>영향 미리보기</Button>}
          {event.state === 'PREVIEWED' && <>
            <Button onClick={() => move(event, 'approvals', '소유 부서 승인', 'SOURCE_OWNER')}>소유 부서 승인</Button>
            {value.canApprovePolicy && <Button onClick={() => move(event, 'approvals', '정책 승인', 'POLICY')}>정책 승인</Button>}
          </>}
          {event.state === 'APPROVED' && value.canManage && <Button onClick={() => move(event, 'apply', '승계 적용')}>적용</Button>}
          {event.state === 'APPLIED' && <Button onClick={() => select(selected === event.id ? '' : event.id)}>관리 대상 확인</Button>}
          {value.canManage && ['DRAFT', 'PREVIEWED', 'APPROVED'].includes(event.state)
            && <Button onClick={() => move(event, 'cancel', '승계 요청 취소')}>요청 취소</Button>}
        </div>
      </article>)}
      {selected && <div>{entries.isPending && <LoadingState label="관리 대상 조회 중" />}
        {entries.isError && <Notice tone="danger">{errorText(entries.error)}</Notice>}
        {entries.data?.map((item) => <p key={item.resourceId} className={styles.text}>
          {item.resourceType} · {item.resourceId} · 등급 {item.classificationLevel ?? '미지정'} · {item.state}
        </p>)}
      </div>}
    </div>
  </section>
}

function Pipelines({ value, confirm }: { value: PipelineDashboard; confirm: (value: Confirm) => void }) {
  const [selected, setSelected] = useState('')
  const [run, setRun] = useState('')
  const active = value.pipelines.find((pipeline) => pipeline.id === value.active)?.code ?? value.active
  const eligible = value.runs.filter((item) => item.pipeline === selected && item.verdict === 'PASS'
    && item.split === 'HOLDOUT' && item.securityPassed && item.leaks === 0)
  const rollback = value.history.some((item) => item.version === selected && item.kind === 'ACTIVATE')
  return <section className={styles.panel}>
    <h2 className={styles.panelHeading}>검색 파이프라인과 평가</h2>
    <div className={styles.body}>
      <p>활성 버전 {active ?? '미설정'}</p>
      <FormField id="pipeline-version" label="파이프라인">
        {(props) => <Select {...props} value={selected} onChange={(event) => { setSelected(event.target.value); setRun('') }}>
          <option value="">버전 선택</option>
          {value.pipelines.map((item) => <option key={item.id} value={item.id}>{item.code} · {item.backend}</option>)}
        </Select>}
      </FormField>
      {selected && selected !== value.active && <>
        <FormField id="pipeline-run" label="통과한 검증 실행">
          {(props) => <Select {...props} value={run} onChange={(event) => setRun(event.target.value)}>
            <option value="">평가 선택</option>
            {eligible.map((item) => <option key={item.id} value={item.id}>{item.task} · {item.id}</option>)}
          </Select>}
        </FormField>
        <div className={styles.actions}>
          <Button disabled={!run} onClick={() => confirm({ title: '검색 파이프라인 활성화',
            path: '/pipelines/' + selected + '/activate', body: { expected_active_version: value.active, gate_eval_run_id: run } })}>활성화</Button>
          <Button disabled={!rollback} onClick={() => confirm({ title: '검색 파이프라인 롤백',
            path: '/pipelines/' + selected + '/rollback', body: { expected_active_version: value.active } })}>롤백</Button>
        </div>
      </>}
      {value.runs.filter((item) => !selected || item.pipeline === selected).map((item) => <details key={item.id} className={styles.section}>
        <summary>{item.task} · {item.split} · {item.verdict}</summary>
        <p className={styles.text}>{item.id} · ACL 누출 {item.leaks ?? '미측정'} · 보안 {item.securityPassed === null ? '미측정' : item.securityPassed ? '통과' : '실패'}</p>
        {item.metrics && <p className={styles.text}>지표 {item.metrics}</p>}
        {item.criteria && <p className={styles.text}>평가 기준 {item.criteria}</p>}
      </details>)}
      {value.history.map((item) => <p key={item.id} className={styles.text}>
        {item.kind} · {formatDateTime(item.time)} · {value.pipelines.find((pipeline) => pipeline.id === item.version)?.code ?? item.version} · {item.reason}
      </p>)}
    </div>
  </section>
}
