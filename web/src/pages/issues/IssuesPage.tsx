// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
// [S030] 2026-11-29 실제 Core 연동 점검에서 찾은 화면 문제 수정
// [S076] 2026-12-28 VOC 처리 도우미 패널(분류 화면)
import { useMutation } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Chip, EmptyState, LoadingState, Notice } from '../../common/components/Feedback'
import { formatDateTime } from '../../common/utils/dateTime'
import { issueApi } from '../../features/issue/api/issueApi'
import type { IssueDetail, IssueRow, SimilarIssue } from '../../features/issue/api/issueApi'
import { FeedbackStrip } from '../../features/feedback/components/FeedbackStrip'
import { IssueChip, StageTrack } from '../../features/issue/components/IssueParts'
import { IssueImportDialog } from '../../features/issue/components/IssueImportDialog'
import { IssueIntakeDialog } from '../../features/issue/components/IssueIntakeDialog'
import { IssueRawDialog } from '../../features/issue/components/IssueRawDialog'
import { AssistantPanel } from '../../features/issue/components/AssistantPanel'
import {
  issueCode, issueGroup, optionLabel, typeOptions, urgencyOptions, useIssueCapabilities, useIssueDetail, useIssueQueue,
  useRefreshIssues, useSimilarIssues,
} from '../../features/issue/model/issue'
import type { IssueGroup } from '../../features/issue/model/issue'
import { useAssignments, useSession } from '../../features/session/model/session'
import type { Session } from '../../features/session/api/sessionApi'
import { useWorkTabs } from '../../features/work-tabs/model/workTabs'
import { IssueWorkspace } from './IssueWorkspace'

const filters: [IssueGroup, string][] = [['triage', '분류 전'], ['active', '처리 중'], ['closed', '종결']]

export function IssuesPage() {
  const { data: session } = useSession()
  return session ? <Issues session={session} /> : null
}

/**
 * S02 VOC 이슈 (design 03~06). One address per issue: before triage it is the master-detail triage view, after
 * triage the same issue opens as the processing stream with the docked inspector (ADR18).
 */
function Issues({ session }: { session: Session }) {
  const { id } = useParams()
  const navigate = useNavigate()
  const queue = useIssueQueue(session)
  const detail = useIssueDetail(session, id ?? null)
  const rows = queue.data?.pages.flatMap((page) => page.items) ?? []

  useEffect(() => {
    if (!id || !detail.data) return
    const issue = detail.data.issue
    useWorkTabs.getState().open({ path: '/issues/' + id, code: issueCode(issue.issueNo), label: (issue.title ?? '이슈').slice(0, 18) })
  }, [id, detail.data])

  if (id && detail.data && issueGroup(detail.data.issue.state) !== 'triage') {
    return <IssueWorkspace session={session} detail={detail.data} />
  }
  return <main className="master-detail">
    <IssueList session={session} rows={rows} selected={id ?? null} loading={queue.isPending} error={queue.error}
      hasMore={Boolean(queue.hasNextPage)} loadingMore={queue.isFetchingNextPage}
      onMore={() => void queue.fetchNextPage()} onSelect={(next) => navigate('/issues/' + next)} />
    <section className="detail-pane" aria-label="이슈 상세">
      {!id ? <div className="issue-detail-empty"><EmptyState title="이슈를 선택해 주세요."
        description="왼쪽 목록에서 VOC 이슈를 고르면 분류·처리 화면이 열립니다." /></div>
        : detail.isPending ? <LoadingState label="이슈 불러오는 중" />
        : detail.isError ? <Notice tone="danger" announce>{apiErrorMessage(detail.error)}</Notice>
        : <TriageView session={session} detail={detail.data} />}
    </section>
  </main>
}

function IssueList({ session, rows, selected, loading, error, hasMore, loadingMore, onMore, onSelect }: {
  session: Session; rows: IssueRow[]; selected: string | null; loading: boolean; error: unknown; hasMore: boolean
  loadingMore: boolean; onMore: () => void; onSelect: (id: string) => void
}) {
  const [filter, setFilter] = useState<IssueGroup>('triage')
  const [dialog, setDialog] = useState<'intake' | 'import' | null>(null)
  const [message, setMessage] = useState('')
  const capabilities = useIssueCapabilities(session)
  const assignments = useAssignments(session)
  const refresh = useRefreshIssues(session)
  const current = assignments.data?.find((item) => item.id === session.assignmentId)
  const department = current ? { id: current.departmentId, name: current.departmentName } : null
  const visible = rows.filter((row) => issueGroup(row.state) === filter)
  // Development only: the demo organization's three synthetic VOCs (EKL_DEMO_ENABLED on Core).
  const samples = useMutation({
    mutationFn: () => issueApi.createSamples(crypto.randomUUID()),
    onSuccess: (result) => { void refresh(); setMessage('시연용 가상 VOC ' + result.issue_ids.length + '건을 접수했습니다. 정제가 끝나면 분류할 수 있습니다.') },
    onError: (failure) => setMessage(apiErrorMessage(failure, '오늘은 이미 샘플 VOC를 만들었습니다.')),
  })

  return <section className="master-pane" aria-label="VOC 이슈 목록">
    <div className="master-pane__head">
      <div className="row-between">
        <h1 className="card__title">VOC 이슈</h1>
        {department && <div className="row-inline">
          {capabilities.data?.intake && <Button size="sm" onClick={() => setDialog('intake')}>테스트 접수</Button>}
          {capabilities.data?.csvImport && <Button size="sm" onClick={() => setDialog('import')}>CSV 반입</Button>}
          {import.meta.env.DEV && capabilities.data?.intake && <Button size="sm" variant="ghost" busy={samples.isPending}
            onClick={() => samples.mutate()}>샘플 VOC 3건</Button>}
        </div>}
      </div>
      <div className="seg-filters" role="group" aria-label="이슈 목록 필터">
        {filters.map(([id, label]) => <button key={id} type="button" aria-pressed={filter === id}
          className={'seg-btn' + (filter === id ? ' is-active' : '')} onClick={() => setFilter(id)}>{label}</button>)}
      </div>
      {message && <Notice tone="success" announce>{message}</Notice>}
    </div>
    {loading ? <div className="master-pane__head"><LoadingState label="이슈 목록 조회 중" /></div>
      : error ? <div className="master-pane__head"><Notice tone="danger" announce>{apiErrorMessage(error)}</Notice></div>
      : !visible.length ? <EmptyState title="표시할 이슈가 없습니다." description="다른 상태를 고르거나 새 VOC를 접수해 주세요." />
      : <ul className="master-list">{visible.map((row) => <li key={row.id}>
        <button type="button" className={'master-row' + (selected === row.id ? ' is-selected' : '')}
          aria-current={selected === row.id ? 'true' : undefined} onClick={() => onSelect(row.id)}>
          <span className="row-between"><span className="code-id">{issueCode(row.issueNo)}</span><IssueChip issue={row} /></span>
          <strong className="board-row__title">{row.title ?? '정제 중인 이슈'}</strong>
          <span className="row-inline">
            {row.state === 'ANALYZED' && <Chip tone="ai">AI 제안</Chip>}
            {row.synthetic && <Chip tone="demo">시연용 가상 VOC</Chip>}
            <span className="card__meta">{formatDateTime(row.receivedAt)}</span>
          </span>
        </button>
      </li>)}</ul>}
    {hasMore && <div className="master-pane__head"><Button size="sm" busy={loadingMore} onClick={onMore}>더 보기</Button></div>}
    {dialog === 'intake' && department && <IssueIntakeDialog session={session} department={department}
      onClose={() => setDialog(null)} onDone={(id) => { setDialog(null); void refresh(); onSelect(id) }} />}
    {dialog === 'import' && department && <IssueImportDialog session={session} department={department}
      onClose={() => setDialog(null)} onDone={(result) => {
        setDialog(null); void refresh()
        setMessage('반입 ' + result.accepted_count + '건, 중복 ' + result.duplicate_count + '건을 처리했습니다.')
      }} />}
  </section>
}

function TriageView({ session, detail }: { session: Session; detail: IssueDetail }) {
  const navigate = useNavigate()
  const refresh = useRefreshIssues(session)
  const assignments = useAssignments(session)
  const current = assignments.data?.find((item) => item.id === session.assignmentId)
  const proposal = detail.proposal
  const [type, setType] = useState(proposal?.type ?? 'INQUIRY')
  const [urgency, setUrgency] = useState(proposal?.urgency ?? 'NORMAL')
  const [reason, setReason] = useState('')
  const [raw, setRaw] = useState(false)
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const key = useRef<{ signature: string; value: string } | null>(null)
  const issue = detail.issue
  // 규칙 결과로 채운 제안(AI 실패)은 AI 제안이 아니므로 다르게 확정해도 사유를 묻지 않는다(서버와 같은 기준)
  const aiProposal = proposal && proposal.mode !== 'RULE_FALLBACK' ? proposal : null
  const departmentDiffers = Boolean(aiProposal?.department && current && aiProposal.department !== current.departmentId)
  const differs = Boolean(aiProposal && (aiProposal.type !== type || aiProposal.urgency !== urgency)) || departmentDiffers
  const similar = useSimilarIssues(session, detail.issue.id, detail.cleanText != null)
  const candidates = similar.data ?? []
  const quarantined = issue.state === 'QUARANTINED'
  const cleaning = issue.state === 'RECEIVED' || issue.state === 'CLEANING'

  async function confirm(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!current) return
    if (differs && !reason.trim()) { setError('AI 제안과 다른 값으로 확정할 때는 사유를 입력해야 합니다.'); return }
    const body = { type_final: type, urgency_final: urgency, primary_department_id: current.departmentId,
      handler_id: session.accountId, override_reason: differs ? reason.trim() : undefined, expected_version: detail.rowVersion }
    const signature = JSON.stringify(body)
    if (key.current?.signature !== signature) key.current = { signature, value: crypto.randomUUID() }
    setPending(true); setError('')
    try {
      await issueApi.triage(issue.id, body, key.current.value)
      await refresh()
    } catch (failure) {
      setError(apiErrorMessage(failure, '이슈 상태가 바뀌었습니다. 다시 확인해 주세요.'))
    } finally { setPending(false) }
  }

  async function duplicateOf(target: IssueRow) {
    const note = window.prompt(issueCode(target.issueNo) + '의 중복으로 연결합니다. 사유를 입력해 주세요.', '같은 증상의 문의')
    if (note === null) return
    setPending(true); setError('')
    try {
      await issueApi.duplicate(issue.id, target.id, note.trim(), detail.rowVersion, crypto.randomUUID())
      await refresh()
    } catch (failure) {
      setError(apiErrorMessage(failure, '대상 이슈 또는 이 이슈의 상태가 바뀌었습니다.'))
    } finally { setPending(false) }
  }

  return <div className="stack">
    <div className="row-between">
      <div className="issue-head-compact">
        <div className="issue-breadcrumb">
          <span className="code-id">{issueCode(issue.issueNo)}</span>
          <IssueChip issue={issue} />
          {issue.synthetic && <Chip tone="demo">포트폴리오 시연용 가상 VOC</Chip>}
        </div>
        <h2 className="page-h1">{issue.title ?? '정제 중인 이슈'}</h2>
      </div>
      {detail.canReadRaw && <Button size="sm" onClick={() => setRaw(true)}>원문 보기</Button>}
    </div>
    <StageTrack state={issue.state} knowledge={false}
      subline={cleaning ? '접수·분류 › 개인정보 정제·AI 분석 중' : quarantined ? '접수·분류 › 정제 실패로 격리됨 · 운영 관리에서 재처리'
        : '접수·분류 › 확정 시 같은 이슈(' + issueCode(issue.issueNo) + ')가 처리 중 상태로 전환됩니다.'} />
    <div className="refined-voc">
      <div className="refined-voc__meta">
        <Chip tone="neutral">정제문 (연락처·개인정보 가림)</Chip>
        <span className="card__meta">접수 시각 {formatDateTime(issue.receivedAt)}{issue.channel ? ' · 채널 ' + issue.channel : ''}</span>
      </div>
      <p className="refined-voc__body">{detail.cleanText ?? (quarantined ? '정제하지 못한 이슈는 내용을 표시하지 않습니다.' : '정제 중입니다.')}</p>
    </div>
    {detail.canTriage && current ? <form className="card" onSubmit={confirm} aria-labelledby="compare-heading">
      <div className="card__head">
        <h3 id="compare-heading" className="card__title">분류 확정 (AI 제안 ↔ 담당자 확정)</h3>
        {!proposal ? <Chip tone="danger">AI 분석 실패 · 직접 분류</Chip>
          : proposal.mode === 'RULE_FALLBACK' ? <Chip tone="danger">AI 실패 · 규칙 결과 · 수동 확인</Chip>
          : proposal.mode === 'MODEL' ? <Chip tone="ai">AI 제안(로컬 LLM) · 신뢰도 % 미표시</Chip>
          : <Chip tone="neutral">키워드 규칙 제안</Chip>}
      </div>
      <div className="card__body stack">
        <table className="compare-table">
          <thead><tr><th scope="col">항목</th><th scope="col" className="col-ai">AI 제안</th>
            <th scope="col">담당자 확정 ({session.displayName})</th></tr></thead>
          <tbody>
            <tr><td><strong>유형</strong></td>
              <td>{proposal ? <><Chip tone="ai">AI 제안</Chip> {optionLabel(typeOptions, proposal.type)}</> : '-'}</td>
              <td><label htmlFor="confirm-type" className="sr-only">유형 확정</label>
                <select id="confirm-type" className="select-input" value={type} onChange={(event) => setType(event.target.value)}>
                  {typeOptions.map(([code, label]) => <option key={code} value={code}>{label}</option>)}
                </select></td></tr>
            <tr><td><strong>긴급도</strong></td>
              <td>{proposal ? <><Chip tone="ai">AI 제안</Chip> {optionLabel(urgencyOptions, proposal.urgency)}</> : '-'}</td>
              <td><label htmlFor="confirm-urgency" className="sr-only">긴급도 확정</label>
                <select id="confirm-urgency" className="select-input" value={urgency} onChange={(event) => setUrgency(event.target.value)}>
                  {urgencyOptions.map(([code, label]) => <option key={code} value={code}>{label}</option>)}
                </select></td></tr>
            <tr><td><strong>메인 부서</strong></td>
              <td>{proposal?.department ? <><Chip tone="ai">AI 제안</Chip> {proposal.department === current.departmentId
                ? current.departmentName : '다른 부서'}</> : '-'}</td>
              <td>{current.departmentName} · 담당자 {session.displayName}</td></tr>
          </tbody>
        </table>
        {proposal?.reason && <p className="card__meta">AI가 든 이유: {proposal.reason}</p>}
        {proposal?.manualCheck && proposal.mode === 'MODEL' && <Notice tone="warning">VOC에 지시처럼 보이는 문장이 있어 제안을 한 번 더 확인해 주세요.</Notice>}
        {proposal && proposal.relatedDepartments.length > 0 && <p className="card__meta">AI가 함께 볼 부서 {proposal.relatedDepartments.length}곳을 제안했습니다. 관련 부서는 처리 화면에서 지정합니다.</p>}
        {proposal && proposal.references.length > 0 && <div className="card__meta">참고 자료 제안: {proposal.references.map((item) => item.title).join(', ')}</div>}
        {differs && <div className="field-group">
          <label htmlFor="override-reason" className="field-label">AI 제안과 다르게 확정한 사유<span className="field-req" aria-hidden="true">*</span></label>
          <input id="override-reason" className={'text-input' + (error && !reason.trim() ? ' is-error' : '')} value={reason}
            onChange={(event) => setReason(event.target.value)} maxLength={2000} />
        </div>}
        {proposal && <FeedbackStrip key={issue.id} target="CLASSIFICATION" subject={{ issue_id: issue.id }}
          question="AI 분류 제안이 도움이 되었나요?" />}
        <DuplicatePicker candidates={candidates} loading={similar.isPending} pending={pending} onPick={(row) => void duplicateOf(row)} />
        {error && <Notice tone="danger" announce>{error}</Notice>}
        <div className="feedback-strip">
          <span className="feedback-strip__text">관련 부서 협업은 분류 확정 뒤 처리 화면에서 요청합니다.</span>
          <Button type="submit" variant="primary" busy={pending}>분류 확정</Button>
        </div>
      </div>
    </form> : !cleaning && !quarantined && <Notice>이 이슈를 분류할 권한이 없거나 이미 처리 중입니다.</Notice>}
    {detail.canTriage && current && <AssistantPanel session={session} issueId={issue.id} />}
    {!detail.canTriage && detail.canLink && <DuplicatePicker candidates={candidates} loading={similar.isPending} pending={pending} onPick={(row) => void duplicateOf(row)} />}
    {detail.links.length > 0 && <section className="stack" aria-label="이슈 연결">
      {detail.links.map((link) => <div key={link.id} className="inspector-item">
        <div className="inspector-item__head"><Chip tone="dup">{link.type === 'DUPLICATE_OF' ? '중복' : '연결'}</Chip>
          <Link to={'/issues/' + link.issueId} className="code-id">{issueCode(link.issueNo)}</Link></div>
      </div>)}
    </section>}
    {raw && <IssueRawDialog id={issue.id} onClose={() => setRaw(false)} />}
    {issue.state === 'CLOSED' && <Button onClick={() => navigate('/issues')}>목록으로</Button>}
  </div>
}

function DuplicatePicker({ candidates, loading, pending, onPick }: {
  candidates: SimilarIssue[]; loading: boolean; pending: boolean; onPick: (row: IssueRow) => void
}) {
  return <div className="stack" style={{ gap: 'var(--space-2)' }}>
    <div className="row-between"><span className="field-label">비슷한 이슈 (중복 후보)</span>
      <span className="card__meta">정제문 글자가 겹치는, 볼 수 있는 이슈 · 연결은 사람이 판단</span></div>
    {loading ? <LoadingState label="비슷한 이슈 찾는 중" />
      : candidates.length ? candidates.map(({ issue: row, level }) => <div key={row.id} className="inspector-item">
      <div className="row-between">
        <div className="row-inline">
          <Link to={'/issues/' + row.id} className="code-id">{issueCode(row.issueNo)}</Link>
          <strong className="inspector-item__title">{row.title}</strong>
          <IssueChip issue={row} />
          <Chip tone={level === 'HIGH' ? 'warning' : 'neutral'}>{level === 'HIGH' ? '많이 비슷함' : '조금 비슷함'}</Chip>
        </div>
        <Button size="sm" busy={pending} onClick={() => onPick(row)}>중복으로 연결</Button>
      </div>
    </div>) : <span className="card__meta">비슷한 이슈가 없습니다.</span>}
  </div>
}
