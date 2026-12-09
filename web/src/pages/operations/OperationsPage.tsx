// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
import { useRef, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError, apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Dialog } from '../../common/components/Dialog'
import { Chip, EmptyState, LoadingState, Notice } from '../../common/components/Feedback'
import { FormField, Select, Textarea, TextInput } from '../../common/components/Fields'
import { Tabs } from '../../common/components/Tabs'
import { formatDateTime, localDateTime } from '../../common/utils/dateTime'
import { operationsApi, operationsCommand } from '../../features/operations/api/operationsApi'
import type {
  Distribution, EmergencyAccess, Job, NoReaderItem, PipelineDashboard, PolicyRequest, Succession, SuccessionDashboard,
} from '../../features/operations/api/operationsApi'
import { RagTracePanel } from './RagTracePanel'
import { PipelineGate, runSummary } from './PipelineGate'
import { FeedbackPromotion } from './FeedbackPromotion'
import { useSession, workspaceKey } from '../../features/session/model/session'
import type { Session } from '../../features/session/api/sessionApi'

type Confirm = { title: string; path: string; body: Record<string, unknown>; reasonKey?: string }
type ConfirmFn = (value: Confirm) => void

function visible(error: unknown) { return !(error instanceof ApiError && error.status === 403) }
function errorText(error: unknown) {
  return apiErrorMessage(error, '현재 상태에서 적용할 수 없습니다. 권한, 승인과 최신 상태를 확인해 주세요.')
}
const levels = ['공개', '사내', '대외비', '제한']
const level = (value: number | null) => value == null ? '미지정' : levels[value] ?? String(value)

export function OperationsPage() {
  const session = useSession().data
  return session ? <Workspace session={session} /> : null
}

/** S11 운영 관리 (design 11): metadata only, never a document or VOC body. Tabs appear only for what this role may use. */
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
  const [tab, setTab] = useState('')
  const refresh = async () => {
    await client.invalidateQueries({ queryKey: workspaceKey(session) })
    setMessage('처리 결과를 갱신했습니다.')
  }
  const queries = [jobs, policies, succession, pipelines]

  const tabs: { id: string; label: string; content: ReactNode }[] = []
  if (pipelines.data) tabs.push({ id: 'pipeline', label: '파이프라인·평가 관문', content: <Pipelines value={pipelines.data} confirm={setConfirm} refresh={refresh} /> })
  if (pipelines.data) tabs.push({ id: 'trace', label: '검색 검증(추적)', content: <RagTracePanel queryKey={queryKey} /> })
  if (emergency.data) tabs.push({ id: 'emergency', label: '긴급 열람', content: <EmergencyRequests value={emergency.data} confirm={setConfirm} /> })
  if (noReaders.data) tabs.push({ id: 'orphan', label: '볼 수 있는 사람이 없는 자료', content: <NoReaders value={noReaders.data} confirm={setConfirm} /> })
  if (jobs.data?.canRetry) tabs.push({ id: 'retry', label: '실패 작업 재처리', content: <Jobs value={jobs.data.jobs} confirm={setConfirm} /> })
  if (policies.data) tabs.push({ id: 'acl', label: '권한 변경 승인 대기', content: <Policies value={policies.data} confirm={setConfirm} /> })
  if (jobs.data) tabs.push({ id: 'dist', label: '배포 현황', content: <Distributions value={jobs.data.distributions} confirm={setConfirm} /> })
  if (succession.data) tabs.push({ id: 'org', label: '조직 승계', content:
    <Successions session={session} value={succession.data} confirm={setConfirm} refresh={refresh} /> })
  const selected = tabs.some((item) => item.id === tab) ? tab : tabs[0]?.id ?? ''

  return <main className="studio-canvas">
    <div className="row-between">
      <div>
        <div className="page-crumb">운영 / 정책 · 감사 · 파이프라인</div>
        <h1 className="page-h1">운영 관리</h1>
      </div>
      <div className="row-inline">
        <Chip tone="security">메타데이터 전용 · 문서·VOC 본문 비노출</Chip>
        <Button size="sm" onClick={() => void refresh()}>다시 조회</Button>
      </div>
    </div>
    {queries.some((query) => query.isPending) && !tabs.length && <LoadingState label="운영 정보 조회 중" />}
    {queries.every((query) => query.isError && !visible(query.error)) && <Notice>현재 소속에서 사용할 수 있는 운영 기능이 없습니다.</Notice>}
    {queries.map((query, index) => query.isError && visible(query.error)
      ? <Notice key={index} tone="danger">{errorText(query.error)}</Notice> : null)}
    {message && <Notice tone="success" announce>{message}</Notice>}
    {tabs.length > 0 && <Tabs label="운영 관리 탭" tabs={tabs} selected={selected} onSelect={setTab} />}
    {confirm && <ConfirmOperation value={confirm} onClose={() => setConfirm(null)} onDone={async () => {
      setConfirm(null)
      await refresh()
    }} />}
  </main>
}

function Card({ title, meta, children, action }: { title: string; meta?: string; children: ReactNode; action?: ReactNode }) {
  return <section className="card">
    <div className="card__head"><h2 className="card__title">{title}</h2>
      {action ?? (meta && <span className="card__meta">{meta}</span>)}</div>
    {children}
  </section>
}

const retryable = ['ParseRequested', 'IndexRequested', 'KnowledgeIndexRequested', 'PipelineDocumentReindex', 'PipelineKnowledgeReindex',
  'VoiceIntakeRequested']
const jobStates: Record<string, 'danger' | 'success' | 'primary' | 'neutral'> = {
  FAILED: 'danger', DONE: 'success', RUNNING: 'primary', PENDING: 'neutral',
}

function Jobs({ value, confirm }: { value: Job[]; confirm: ConfirmFn }) {
  return <Card title="실패 작업 재처리" meta="파싱·색인·배포 작업의 오류 코드만 표시">
    {!value.length ? <EmptyState title="조회할 수 있는 작업이 없습니다." description="실패한 작업이 생기면 표시됩니다." />
      : <div className="table-scroll"><table className="ledger-table">
        <caption className="sr-only">처리 작업</caption>
        <thead><tr><th scope="col">작업</th><th scope="col">상태</th><th scope="col">시도</th><th scope="col">오류</th>
          <th scope="col">등록 시각</th><th scope="col"><span className="sr-only">동작</span></th></tr></thead>
        <tbody>{value.map((job) => <tr key={job.id}>
          <td><strong>{job.event}</strong><div className="board-row__meta">{job.resourceType} · <span className="code-id">{job.resourceId}</span></div></td>
          <td><Chip tone={jobStates[job.state] ?? 'neutral'}>{job.state}</Chip></td>
          <td>{job.attempts}회</td>
          <td>{job.error ?? '-'}</td>
          <td>{formatDateTime(job.createdAt)}</td>
          <td>{job.state === 'FAILED' && retryable.includes(job.event) && job.error !== 'VOICE_REVIEW_REQUIRED'
            && <Button size="sm" onClick={() => confirm({ title: '실패 작업 재처리', path: '/jobs/' + job.id + '/retry', body: {} })}>재처리</Button>}</td>
        </tr>)}</tbody>
      </table></div>}
  </Card>
}

function Distributions({ value, confirm }: { value: Distribution[]; confirm: ConfirmFn }) {
  return <Card title="지식 배포 현황" meta="부서 지식함 전달·열람 확인 메타데이터">
    {!value.length ? <EmptyState title="조회할 수 있는 배포가 없습니다." description="지식이 게시되면 배포 기록이 생깁니다." />
      : <div className="table-scroll"><table className="ledger-table">
        <caption className="sr-only">배포 현황</caption>
        <thead><tr><th scope="col">배포</th><th scope="col">상태</th><th scope="col">전달</th><th scope="col">실패</th>
          <th scope="col">열람 확인</th><th scope="col"><span className="sr-only">동작</span></th></tr></thead>
        <tbody>{value.map((row) => <tr key={row.id}>
          <td><strong>{row.trigger}</strong><div className="board-row__meta">{formatDateTime(row.createdAt)}</div></td>
          <td><Chip tone={row.state.includes('FAILED') ? 'danger' : row.state === 'DELIVERED' ? 'success' : 'neutral'}>{row.state}</Chip></td>
          <td>{row.delivered}</td><td>{row.failed}</td><td>{row.acknowledged}</td>
          <td>{['FAILED', 'PARTIAL_FAILED'].includes(row.state) && <Button size="sm" onClick={() => confirm({
            title: '배포 실패 건 재전달', path: '/distributions/' + row.id + '/redeliver', body: {},
          })}>재전달</Button>}</td>
        </tr>)}</tbody>
      </table></div>}
  </Card>
}

function Policies({ value, confirm }: { value: PolicyRequest[]; confirm: ConfirmFn }) {
  return <Card title="권한 변경 승인 대기" meta="대상과 변경 방향만 표시">
    {!value.length ? <EmptyState title="권한 변경 요청이 없습니다." description="승인이 필요한 권한 변경이 생기면 표시됩니다." />
      : <ul className="flat-list">{value.map((request) => <li key={request.id} className="flat-list__item">
        <div className="flat-list__main">
          <span className="flat-list__title">{request.type} · <span className="code-id">{request.resourceId}</span></span>
          <span className="flat-list__meta">{request.reason}</span>
          {request.edit && <span className="flat-list__meta">
            {request.edit.detach ? '상속 해제 · ' : ''}
            {request.edit.add?.map((rule) => '추가 ' + rule.principalId + ' ' + rule.action + ' ' + rule.effect).join(', ')}
            {request.edit.remove?.length ? ' · ' + request.edit.remove.map((rule) => '삭제 ' + rule.principalId + ' ' + rule.action).join(', ') : ''}
          </span>}
          {request.move && <span className="flat-list__meta">대상 폴더 {request.move.target_folder_id ?? '최상위'}</span>}
        </div>
        {request.state === 'PENDING' ? <div className="row-inline">
          <Button size="sm" variant="primary" onClick={() => confirm({ title: '권한 변경 승인',
            path: '/policy-change-requests/' + request.id + '/decision', body: { decision: 'APPROVE', expected_version: request.version } })}>승인</Button>
          <Button size="sm" variant="danger" onClick={() => confirm({ title: '권한 변경 반려',
            path: '/policy-change-requests/' + request.id + '/decision', body: { decision: 'REJECT', expected_version: request.version } })}>반려</Button>
        </div> : <Chip tone="neutral">{request.state}</Chip>}
      </li>)}</ul>}
  </Card>
}

const resolutions = [['SUCCESSION', '승계 적용 기록'], ['POLICY_CHANGE', '권한 재설정 기록'], ['RETIRED', '폐기 기록']] as const

function NoReaders({ value, confirm }: { value: NoReaderItem[]; confirm: ConfirmFn }) {
  return <Card title="볼 수 있는 사람이 없는 자료" meta="열람 가능 권한자 0명 · 본문 비노출">
    {!value.length ? <EmptyState title="해당 자료가 없습니다." description="부서 폐지나 발령 해제로 읽을 사람이 없어진 자료가 생기면 표시됩니다." />
      : <ul className="flat-list">{value.map((item) => <li key={item.id} className="flat-list__item">
        <div className="flat-list__main">
          <span className="flat-list__title">{item.title ?? item.resourceType + ' ' + item.resourceId}</span>
          <span className="flat-list__meta">소유 부서 {item.ownerDepartment ?? '-'} · 등급 {level(item.classification)} · {item.detectedBy} · {formatDateTime(item.detectedAt)}</span>
        </div>
        <div className="row-inline">
          {resolutions.map(([resolution, label]) => <Button key={resolution} size="sm" onClick={() => confirm({
            title: label, path: '/admin/no-reader-items/' + item.id + '/resolve', body: { resolution }, reasonKey: 'note',
          })}>{label}</Button>)}
          {item.canRequestEmergency && <Button size="sm" variant="ghost" onClick={() => confirm({
            title: '긴급 열람 신청(4시간, 보기만 가능)', path: '/emergency-access-requests',
            body: { resource_id: item.resourceId, minutes: 240 },
          })}>긴급 열람 신청</Button>}
        </div>
      </li>)}</ul>}
  </Card>
}

const emergencyStates: Record<string, [string, 'warning' | 'primary' | 'danger' | 'neutral']> = {
  REQUESTED: ['승인 대기', 'warning'], APPROVED: ['열람 중', 'primary'], REJECTED: ['반려', 'danger'],
  REVOKED: ['회수', 'neutral'], CANCELLED: ['취소', 'neutral'],
}

function EmergencyRequests({ value, confirm }: { value: EmergencyAccess[]; confirm: ConfirmFn }) {
  return <Card title="긴급 열람 (신청·승인·회수)" meta="본문 미노출 · 사유/기한 필수">
    <div className="card__body"><p className="card__meta">관리자라도 역할만으로 본문을 볼 수 없습니다. 승인되면 만료 시각까지 그 자료를 직접 열어 보기만
      할 수 있고, 검색·AI 답변 근거·다운로드에는 쓰이지 않으며 열 때마다 기록됩니다.</p></div>
    {!value.length ? <EmptyState title="긴급 열람 기록이 없습니다." description="긴급 열람을 신청하면 표시됩니다." />
      : <ul className="flat-list">{value.map((item) => {
        const [label, tone] = item.expired ? ['만료', 'neutral' as const] : emergencyStates[item.state] ?? [item.state, 'neutral' as const]
        return <li key={item.id} className="flat-list__item">
          <div className="flat-list__main">
            <span className="flat-list__title">대상 ID: <span className="code-id">{item.resourceId}</span> · {item.reason}</span>
            <span className="flat-list__meta">신청 {item.requester} · {item.resourceType} · 소유 부서 {item.ownerDepartment ?? '-'} · 등급 {level(item.classification)}
              {' · '}{item.minutes}분{item.expiresAt ? ' · 만료 ' + formatDateTime(item.expiresAt) : ''}</span>
          </div>
          <div className="row-inline">
            <Chip tone={tone}>{label}</Chip>
            {item.canDecide && <>
              <Button size="sm" onClick={() => confirm({ title: '긴급 열람 승인', path: '/emergency-access-requests/' + item.id + '/decision',
                body: { decision: 'APPROVE', expected_version: item.rowVersion } })}>승인</Button>
              <Button size="sm" variant="danger" onClick={() => confirm({ title: '긴급 열람 반려', path: '/emergency-access-requests/' + item.id + '/decision',
                body: { decision: 'REJECT', expected_version: item.rowVersion } })}>반려</Button>
            </>}
            {item.canRevoke && <Button size="sm" variant="danger" onClick={() => confirm({
              title: '긴급 열람 회수', path: '/emergency-access-requests/' + item.id + '/revoke', body: { expected_version: item.rowVersion },
            })}>회수</Button>}
            {item.canCancel && <Button size="sm" variant="ghost" onClick={() => confirm({
              title: '긴급 열람 신청 취소', path: '/emergency-access-requests/' + item.id + '/cancel', body: { expected_version: item.rowVersion },
            })}>신청 취소</Button>}
          </div>
        </li>
      })}</ul>}
  </Card>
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
    <form className="form-stack" onSubmit={(event) => void submit(event)}>
      <FormField id="operation-reason" label="사유" required>
        {(props) => <Textarea {...props} name="reason" required maxLength={1000} />}
      </FormField>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions"><Button onClick={onClose} disabled={mutation.isPending}>닫기</Button>
        <Button type="submit" variant="primary" busy={mutation.isPending}>확인</Button></div>
    </form>
  </Dialog>
}

function Successions({ session, value, confirm, refresh }: {
  session: Session; value: SuccessionDashboard; confirm: ConfirmFn; refresh: () => Promise<void>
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

  return <div className="stack">
    {value.canManage && <Card title="승계 요청 등록" meta="폴더·지식·진행 중 VOC 이슈의 담당 부서 승계">
      <form className="card__body form-stack" onSubmit={(event) => void submit(event)}>
        <div className="split-2">
          {([['source', '폐지 부서'], ['successor', '승계 부서']] as const).map(([id, label]) =>
            <FormField key={id} id={'succession-' + id} label={label} required>
              {(props) => <Select {...props} name={id} required defaultValue="">
                <option value="" disabled>부서 선택</option>
                {value.departments.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
              </Select>}
            </FormField>)}
        </div>
        <FormField id="succession-date" label="적용 시각" required>
          {(props) => <TextInput {...props} name="effective" type="datetime-local" defaultValue={localDateTime()} required />}
        </FormField>
        {error && <Notice tone="danger" announce>{error}</Notice>}
        <div className="form-actions"><Button type="submit" variant="primary" busy={creating}>승계 요청 등록</Button></div>
      </form>
    </Card>}
    <Card title="조직 승계 진행">
      {!value.events.length ? <EmptyState title="승계 요청이 없습니다." description="부서가 폐지되면 승계 요청을 등록해 주세요." />
        : <ul className="flat-list">{value.events.map((event) => <li key={event.id} className="flat-list__item">
          <div className="flat-list__main">
            <span className="flat-list__title">{name(event.source)} → {name(event.successor)}</span>
            <span className="flat-list__meta">{formatDateTime(event.effectiveAt)}{event.resources != null
              && ' · 관리 대상 ' + event.resources + '건 · 제한 검토 ' + event.highClass + '건'}</span>
          </div>
          <div className="row-inline">
            <Chip tone={event.state === 'APPLIED' ? 'success' : event.state === 'CANCELLED' ? 'neutral' : 'warning'}>{event.state}</Chip>
            {event.state === 'DRAFT' && value.canManage && <Button size="sm" onClick={() => move(event, 'preview', '승계 영향 미리보기')}>영향 미리보기</Button>}
            {event.state === 'PREVIEWED' && <>
              <Button size="sm" onClick={() => move(event, 'approvals', '소유 부서 승인', 'SOURCE_OWNER')}>소유 부서 승인</Button>
              {value.canApprovePolicy && <Button size="sm" onClick={() => move(event, 'approvals', '정책 승인', 'POLICY')}>정책 승인</Button>}
            </>}
            {event.state === 'APPROVED' && value.canManage && <Button size="sm" variant="primary" onClick={() => move(event, 'apply', '승계 적용')}>적용</Button>}
            {event.state === 'APPLIED' && <Button size="sm" onClick={() => select(selected === event.id ? '' : event.id)}>관리 대상 확인</Button>}
            {value.canManage && ['DRAFT', 'PREVIEWED', 'APPROVED'].includes(event.state)
              && <Button size="sm" variant="ghost" onClick={() => move(event, 'cancel', '승계 요청 취소')}>요청 취소</Button>}
          </div>
        </li>)}</ul>}
      {selected && <div className="card__body stack">
        {entries.isPending && <LoadingState label="관리 대상 조회 중" />}
        {entries.isError && <Notice tone="danger">{errorText(entries.error)}</Notice>}
        {entries.data?.map((item) => <span key={item.resourceId} className="card__meta">
          {item.resourceType} · <span className="code-id">{item.resourceId}</span> · 등급 {level(item.classificationLevel)} · {item.state}
        </span>)}
      </div>}
    </Card>
  </div>
}

function Pipelines({ value, confirm, refresh }: { value: PipelineDashboard; confirm: ConfirmFn; refresh: () => Promise<void> }) {
  const [selected, setSelected] = useState('')
  const [run, setRun] = useState('')
  const code = (id: string | null) => value.pipelines.find((pipeline) => pipeline.id === id)?.code ?? id ?? '미설정'
  const eligible = value.runs.filter((item) => item.pipeline === selected && item.verdict === 'PASS'
    && item.split === 'HOLDOUT' && item.task === 'ACL_LEAK' && item.securityPassed && item.leaks === 0)
  const rollback = value.history.some((item) => item.version === selected && item.kind === 'ACTIVATE')
  return <>
    <Card title="내부 AI 파이프라인 구성 · 평가 관문" meta={'현재 활성 ' + code(value.active)}>
      <div className="card__body form-stack">
        <div className="split-2">
          <FormField id="pipeline-version" label="구성 버전">
            {(props) => <Select {...props} value={selected} onChange={(event) => { setSelected(event.target.value); setRun('') }}>
              <option value="">버전 선택</option>
              {value.pipelines.map((item) => <option key={item.id} value={item.id}>{item.code} · {item.backend}{item.id === value.active ? ' (활성)' : ''}</option>)}
            </Select>}
          </FormField>
          {selected && selected !== value.active && <FormField id="pipeline-run" label="통과한 검증 실행 (HOLDOUT · 권한 누출 0건)">
            {(props) => <Select {...props} value={run} onChange={(event) => setRun(event.target.value)}>
              <option value="">평가 선택</option>
              {eligible.map((item) => <option key={item.id} value={item.id}>{item.task} · {item.id}</option>)}
            </Select>}
          </FormField>}
        </div>
        {selected && selected !== value.active && <PipelineGate value={value} selected={selected} refresh={refresh} />}
        {selected && selected !== value.active && <div className="form-actions">
          <Button size="sm" disabled={!rollback} onClick={() => confirm({ title: '검색 파이프라인 롤백',
            path: '/pipelines/' + selected + '/rollback', body: { expected_active_version: value.active } })}>롤백</Button>
          <Button size="sm" variant="primary" disabled={!run} onClick={() => confirm({ title: '검색 파이프라인 활성화',
            path: '/pipelines/' + selected + '/activate', body: { expected_active_version: value.active, gate_eval_run_id: run } })}>
            {run ? code(selected) + ' 활성화' : eligible.length ? '통과한 평가를 선택하세요' : '활성화 불가 (통과한 평가 없음)'}</Button>
        </div>}
      </div>
      {value.runs.length > 0 && <div className="table-scroll"><table className="ledger-table">
        <caption className="sr-only">평가 실행</caption>
        <thead><tr><th scope="col">구성 버전</th><th scope="col">평가</th><th scope="col">평가 관문</th>
          <th scope="col">권한 누출 검사</th><th scope="col">보안</th></tr></thead>
        <tbody>{value.runs.filter((item) => !selected || item.pipeline === selected).map((item) => <tr key={item.id}
          className={item.pipeline === value.active ? 'is-selected' : undefined}>
          <td><span className="code-id">{code(item.pipeline)}</span>{item.pipeline === value.active && <> <Chip tone="primary">활성 사용 중</Chip></>}</td>
          <td><strong>{item.task}</strong><div className="board-row__meta">{item.split}{item.metrics ? ' · ' + runSummary(item.metrics) : ''}</div></td>
          <td><Chip tone={item.verdict === 'PASS' ? 'success' : item.verdict === 'FAIL' ? 'danger' : 'neutral'}>{item.verdict}</Chip></td>
          <td>{item.leaks == null ? '미측정' : item.leaks === 0 ? '권한 누출 0건' : <strong>권한 누출 {item.leaks}건 검출</strong>}</td>
          <td>{item.securityPassed === null ? '미측정' : item.securityPassed ? '통과' : '실패'}</td>
        </tr>)}</tbody>
      </table></div>}
    </Card>
    <Card title="답변 피드백 → 평가 질문" meta="다른 운영자가 검토해 DEV 묶음에만 추가 · 관문 판정용 HOLDOUT은 그대로">
      <FeedbackPromotion items={value.feedback} refresh={refresh} />
    </Card>
    {value.history.length > 0 && <Card title="활성화 이력">
      <ul className="flat-list">{value.history.map((item) => <li key={item.id} className="flat-list__item">
        <div className="flat-list__main">
          <span className="flat-list__title">{item.kind} · {code(item.version)}</span>
          <span className="flat-list__meta">{formatDateTime(item.time)} · {item.reason}</span>
        </div>
      </li>)}</ul>
    </Card>}
  </>
}
