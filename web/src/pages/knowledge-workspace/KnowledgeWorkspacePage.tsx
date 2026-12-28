// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S013] 2026-11-29 출처 개정 시 지식을 숨기지 않고 재검토 표시
// [S018] 2026-11-29 지식 상신 회수
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
// [S030] 2026-11-29 실제 Core 연동 점검에서 찾은 화면 문제 수정
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S073] 2026-12-28 AI 원안을 사람 수정본과 따로 보여 줌
import { useInfiniteQuery, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Dialog } from '../../common/components/Dialog'
import { Chip, EmptyState, LoadingState, Notice } from '../../common/components/Feedback'
import { FormField, Textarea } from '../../common/components/Fields'
import { formatDateTime } from '../../common/utils/dateTime'
import { uuidPattern } from '../../common/utils/uuid'
import { DistributionDialog } from '../../features/knowledge/components/DistributionDialog'
import { SourceDialog } from '../../features/knowledge/components/SourceDialog'
import { KnowledgeBody } from '../../features/knowledge/components/KnowledgeBody'
import { FeedbackStrip } from '../../features/feedback/components/FeedbackStrip'
import { useIssueDetail } from '../../features/issue/model/issue'
import { knowledgeDraftApi } from '../../features/knowledge/api/knowledgeDraftApi'
import { knowledgeWorkspaceApi, type AiDraft, type KnowledgeDraftDetail, type LineAdjustments, type ReviewDecision } from '../../features/knowledge/api/knowledgeWorkspaceApi'
import type { Session } from '../../features/session/api/sessionApi'
import { useSession, workspaceKey } from '../../features/session/model/session'

const states: Record<string, [string, 'neutral' | 'warning' | 'success' | 'primary' | 'danger']> = {
  DRAFT: ['초안', 'neutral'], REVIEW: ['승인 대기', 'warning'], APPROVED: ['승인', 'success'], PUBLISHED: ['게시', 'success'],
  RETIRED: ['폐기', 'neutral'],
}
const kinds: Record<string, string> = { REFERENCE: '참고 자료', SOLUTION: '해결 방법', LESSON: '교훈' }
const decisionLabels = { APPROVE: '승인하고 게시', RETURN: '보완 요청', REJECT: '반려' }
type View = 'drafts' | 'reviews'

export function KnowledgeWorkspacePage() {
  const { data: session } = useSession()
  return session ? <Workspace session={session} /> : null
}

/** S07 지식 승인 (design 07a 작성자 · 07b 승인자). The list picks a version; the version opens the drafter or approver view. */
function Workspace({ session }: { session: Session }) {
  const [params, setParams] = useSearchParams()
  const id = params.get('version') ?? ''
  const view: View = params.get('view') === 'reviews' ? 'reviews' : 'drafts'
  const [flash, setFlash] = useState('')
  if (uuidPattern.test(id)) return <VersionView key={id} session={session} version={id}
    back={(message?: string) => { setFlash(message ?? ''); setParams({ view }) }} />
  return <main className="master-detail">
    <section className="master-pane" aria-label="지식 목록">
      <div className="master-pane__head">
        <h1 className="card__title">지식 승인</h1>
        <div className="seg-filters" role="group" aria-label="지식 업무 선택">
          <button type="button" className={'seg-btn' + (view === 'drafts' ? ' is-active' : '')} aria-pressed={view === 'drafts'}
            onClick={() => setParams({})}>내 초안</button>
          <button type="button" className={'seg-btn' + (view === 'reviews' ? ' is-active' : '')} aria-pressed={view === 'reviews'}
            onClick={() => setParams({ view: 'reviews' })}>승인 대기</button>
        </div>
      </div>
      {flash && <div className="master-pane__head"><Notice tone="success" announce>{flash}</Notice></div>}
      <DraftList session={session} view={view} onSelect={(version) => setParams({ view, version })} />
    </section>
    <section className="detail-pane" aria-label="지식 상세">
      <EmptyState title="지식을 선택해 주세요." description={view === 'reviews'
        ? '내 차례인 합의·승인 건을 고르면 원래 이슈 처리 결과와 초안을 나란히 대조할 수 있습니다.'
        : '종결 때 지식으로 남긴 이슈의 초안을 고르면 확인·편집해 올릴 수 있습니다.'} />
    </section>
  </main>
}

function DraftList({ session, view, onSelect }: { session: Session; view: View; onSelect: (id: string) => void }) {
  const query = useInfiniteQuery({
    queryKey: [...workspaceKey(session), 'knowledge-list', view],
    queryFn: ({ pageParam, signal }) => knowledgeWorkspaceApi.list(view, pageParam, signal),
    initialPageParam: null as string | null,
    getNextPageParam: (page) => page.nextCursor,
  })
  const rows = query.data?.pages.flatMap((page) => page.items) ?? []
  if (query.isPending) return <div className="master-pane__head"><LoadingState label="지식 목록 조회 중" /></div>
  if (query.isError) return <div className="master-pane__head"><Notice tone="danger" announce action={
    <Button size="sm" onClick={() => void query.refetch()}>다시 조회</Button>}>{apiErrorMessage(query.error)}</Notice></div>
  if (!rows.length) return <EmptyState title={view === 'reviews' ? '승인할 지식이 없습니다.' : '작성 중인 초안이 없습니다.'}
    description={view === 'reviews' ? '내 차례인 합의·승인이 생기면 표시됩니다.' : '이슈를 종결할 때 지식으로 남기기를 선택하면 초안이 생깁니다.'} />
  return <>
    <ul className="master-list">{rows.map((row) => {
      const [label, tone] = states[row.state] ?? [row.state, 'neutral']
      return <li key={row.id}><button type="button" className="master-row" onClick={() => onSelect(row.id)}>
        <span className="row-between"><Chip tone="ai">AI 초안 기반</Chip><Chip tone={tone}>{label}</Chip></span>
        <strong className="board-row__title">{row.title}</strong>
        <span className="card__meta">{kinds[row.kind] ?? row.kind} · v{row.versionNumber}</span>
      </button></li>
    })}</ul>
    {query.hasNextPage && <div className="master-pane__head"><Button size="sm" busy={query.isFetchingNextPage}
      onClick={() => void query.fetchNextPage()}>더 보기</Button></div>}
  </>
}

function Route({ detail }: { detail: KnowledgeDraftDetail }) {
  const step = detail.approval
  const submitted = detail.version.state !== 'DRAFT'
  const agreeing = step?.kind === 'AGREE' && step.state === 'OPEN'
  const approving = submitted && !agreeing && detail.version.state === 'REVIEW'
  const done = detail.version.state === 'PUBLISHED' || detail.version.state === 'APPROVED'
  return <div className="approval-route" aria-label="승인 경로">
    <span className={'route-node' + (submitted ? ' route-node--done' : ' route-node--active')}>{submitted ? '✓ ' : ''}1. 올림</span>
    <span aria-hidden="true">→</span>
    <span className="route-parallel-group" aria-label="관련 부서 병렬 합의">
      <span className="route-parallel-group__label">2. 합의 (관련 부서)</span>
      <Chip tone={agreeing ? 'warning' : submitted ? 'success' : 'neutral'}>{agreeing ? '합의 진행 중' : submitted ? '합의 완료 또는 해당 없음' : '대기'}</Chip>
    </span>
    <span aria-hidden="true">→</span>
    <span className={'route-node' + (done ? ' route-node--done' : approving ? ' route-node--active' : '')}
      aria-current={approving ? 'step' : undefined}>{done ? '✓ ' : approving ? '● ' : ''}3. 승인·게시</span>
  </div>
}

function VersionView({ session, version, back }: { session: Session; version: string; back: (message?: string) => void }) {
  const queryKey = [...workspaceKey(session), 'knowledge-detail', version]
  const client = useQueryClient()
  const query = useQuery({ queryKey, queryFn: ({ signal }) => knowledgeWorkspaceApi.detail(version, signal) })
  const [command, setCommand] = useState<ReviewDecision | 'SUBMIT' | 'WITHDRAW' | null>(null)
  const [distributing, setDistributing] = useState(false)
  const [addingSource, setAddingSource] = useState(false)
  const [message, setMessage] = useState('')
  if (query.isPending) return <main className="studio-canvas"><LoadingState label="지식 버전 조회 중" /></main>
  if (query.isError) return <main className="studio-canvas"><Notice tone="danger" announce action={
    <Button size="sm" onClick={() => void query.refetch()}>다시 조회</Button>}>{apiErrorMessage(query.error)}</Notice>
    <div><Button onClick={() => back()}>목록으로</Button></div></main>
  const detail = query.data
  async function removeSource(source: string) {
    try {
      await knowledgeWorkspaceApi.removeSource(detail, source)
      setMessage('근거를 뺐습니다.')
      void client.invalidateQueries({ queryKey })
    } catch (failure) { setMessage(apiErrorMessage(failure)) }
  }
  const [label, tone] = states[detail.version.state] ?? [detail.version.state, 'neutral']
  const issueSource = detail.sources.find((source) => source.issueId)
  const done = (text: string, decided: boolean) => {
    setCommand(null)
    // After a decision the step is no longer the reviewer's; the version may not be readable any more.
    if (decided) { void client.invalidateQueries({ queryKey: [...workspaceKey(session), 'knowledge-list'] }); back(text); return }
    setMessage(text)
    void client.invalidateQueries({ queryKey })
    void client.invalidateQueries({ queryKey: [...workspaceKey(session), 'knowledge-list'] })
  }
  const head = <div className="row-between">
    <div className="issue-head-compact">
      <div className="issue-breadcrumb">
        <button type="button" className="btn btn--link" onClick={() => back()}>지식 승인</button>
        <span aria-hidden="true">/</span>
        <Chip tone="ai">AI 초안</Chip>
        <Chip tone={tone}>v{detail.version.versionNumber} · {label}</Chip>
      </div>
      <h1 className="page-h1">{detail.version.title}</h1>
    </div>
  </div>
  const notices = <>
    {detail.approval?.reason && <Notice tone="warning" title="결재 사유">{detail.approval.reason}</Notice>}
    {message && <Notice tone="success" announce>{message}</Notice>}
  </>
  const dialog = command && <ReviewDialog detail={detail} command={command} onClose={() => setCommand(null)} onDone={done} />

  if (detail.approval?.canDecide) return <main className="studio-canvas">
    {head}
    <Route detail={detail} />
    {notices}
    <div className="split-2">
      {issueSource?.issueId ? <IssueResult session={session} id={issueSource.issueId} />
        : <section className="card"><div className="card__head"><h2 className="card__title">원래 자료</h2></div>
          <div className="card__body"><Sources detail={detail} /></div></section>}
      <section className="card" aria-labelledby="draft-compare-head">
        <div className="card__head">
          <h2 id="draft-compare-head" className="card__title">올라온 지식 초안 (v{detail.version.versionNumber})</h2>
          <Chip tone="ai">AI 초안 · 담당자 검토</Chip>
        </div>
        <div className="card__body stack">
          <KnowledgeBody text={detail.body} />
          <Sources detail={detail} />
        </div>
      </section>
    </div>
    <section className="decision-card" aria-label="승인자 결정">
      <div className="row-between">
        <span className="card__meta">원래 이슈 처리 결과와 초안, 공식 근거를 대조한 뒤 승인하면 공식 지식으로 게시됩니다.</span>
        <div className="row-inline">
          <Button onClick={() => setCommand('RETURN')}>보완 요청</Button>
          <Button variant="danger" onClick={() => setCommand('REJECT')}>반려</Button>
          <Button variant="primary" onClick={() => setCommand('APPROVE')}>
            {detail.approval.kind === 'AGREE' ? '합의 승인' : decisionLabels.APPROVE}</Button>
        </div>
      </div>
    </section>
    {dialog}
  </main>

  return <main className="inspector-layout">
    <section className="issue-stream" aria-label="지식 초안">
      {head}
      <Route detail={detail} />
      {notices}
      {detail.canEdit ? <DraftEditor detail={detail} onSubmit={detail.canSubmit ? () => setCommand('SUBMIT') : undefined}
        onSaved={(body, rowVersion) => {
          client.setQueryData<KnowledgeDraftDetail>(queryKey, { ...detail, body, rowVersion })
          void client.invalidateQueries({ queryKey })
        }} /> : <section className="card" aria-labelledby="knowledge-body">
        <div className="card__head"><h2 id="knowledge-body" className="card__title">본문</h2></div>
        <div className="card__body"><KnowledgeBody text={detail.body} /></div>
      </section>}
      {detail.ai_draft && <AiOriginal draft={detail.ai_draft} />}
      {detail.canEdit && <FeedbackStrip key={detail.version.id} target="KNOWLEDGE_DRAFT"
        subject={{ knowledge_version_id: detail.version.id }} question="AI 초안 품질 피드백" />}
      {!detail.canEdit && detail.canSubmit && <div><Button variant="primary" onClick={() => setCommand('SUBMIT')}>올리기</Button></div>}
      {detail.canWithdraw && <div><Button onClick={() => setCommand('WITHDRAW')}>올림 회수</Button></div>}
      {detail.canDistribute && <section className="decision-card" aria-label="추가 배포">
        <div className="row-between">
          <span className="card__meta">게시된 지식을 다른 부서의 부서 지식함에도 보냅니다. 받는 사람은 전달 시점에 열람 권한을 다시 확인합니다.</span>
          <Button onClick={() => setDistributing(true)}>추가 배포</Button>
        </div>
      </section>}
      {addingSource && <SourceDialog detail={detail} onClose={() => setAddingSource(false)}
        onDone={() => { setAddingSource(false); setMessage('공식 근거를 추가했습니다.'); void client.invalidateQueries({ queryKey }) }} />}
      {distributing && <DistributionDialog versionId={detail.version.id} onClose={() => setDistributing(false)}
        onDone={() => { setDistributing(false); setMessage('배포를 요청했습니다. 열람 가능한 사람에게 전달됩니다.') }} />}
    </section>
    <aside className="properties-rail" aria-label="공식 근거 및 게시 안내">
      <section className="prop-section" aria-labelledby="d-ev-title">
        <div className="prop-section__head">
          <h2 id="d-ev-title" className="prop-section__title">공식 근거</h2>
          {detail.canEdit && <Button size="sm" onClick={() => setAddingSource(true)}>근거 추가</Button>}
        </div>
        <Sources detail={detail} onRemove={detail.canEdit ? (source) => void removeSource(source) : undefined} />
      </section>
      <section className="prop-section" aria-labelledby="d-scope-title">
        <h2 id="d-scope-title" className="prop-section__title">지식 속성</h2>
        <dl className="prop-dl">
          <dt>종류</dt><dd>{kinds[detail.version.kind] ?? detail.version.kind}</dd>
          <dt>상태</dt><dd><Chip tone={tone}>{label}</Chip></dd>
          <dt>승인자</dt><dd>소유 부서 승인자 (올린 사람과 분리)</dd>
        </dl>
      </section>
      <section className="prop-section" aria-labelledby="d-rule-title">
        <h2 id="d-rule-title" className="prop-section__title">게시 안내</h2>
        <p className="card__meta">승인이 완료되면 색인(검색 준비 중 → 검색 가능)이 끝나는 즉시 대상 부서의 부서 지식함으로 배포됩니다.</p>
      </section>
    </aside>
    {dialog}
  </main>
}

function Sources({ detail, onRemove }: { detail: KnowledgeDraftDetail; onRemove?: (source: string) => void }) {
  if (!detail.sources.length) return <p className="card__meta">연결된 근거가 없습니다.</p>
  return <ul className="inspector-list">{detail.sources.map((source, index) => <li key={index} className="inspector-item">
    {source.role === 'RELATED' && onRemove && source.id && <div className="row-between">
      <span className="card__meta">추가 근거</span>
      <Button size="sm" variant="ghost" onClick={() => onRemove(source.id!)}>빼기</Button></div>}
    <Link className="inspector-item__title" to={source.documentId ? '/documents?document=' + encodeURIComponent(source.documentId)
      : '/issues/' + encodeURIComponent(source.issueId ?? '')}>{source.title}</Link>
    <span className="inspector-item__meta">{source.documentId ? '문서' : '이슈 처리 결과'}
      {source.versionNumber != null && ' · v' + source.versionNumber}{source.locator && ' · ' + source.locator}</span>
    {source.current === false && <Chip tone="warning">출처 개정됨 · 재검토 필요</Chip>}
  </li>)}</ul>
}

function IssueResult({ session, id }: { session: Session; id: string }) {
  const issue = useIssueDetail(session, id)
  return <section className="card" aria-labelledby="orig-issue-head">
    <div className="card__head">
      <h2 id="orig-issue-head" className="card__title">원래 이슈 처리 결과</h2>
      {issue.data?.issue.state === 'CLOSED' && <Chip tone="success">종결 확정</Chip>}
    </div>
    <div className="card__body stack">
      {issue.isPending ? <LoadingState label="이슈 조회 중" />
        : issue.isError ? <p className="card__meta">이 이슈를 볼 권한이 없어 처리 결과를 표시하지 않습니다.</p>
        : <>
          <div className="refined-voc">
            <div className="refined-voc__meta"><Chip tone="neutral">확정 처리 결과</Chip>
              {issue.data.decision && <span className="card__meta">{formatDateTime(issue.data.decision.decidedAt)}</span>}</div>
            <p className="refined-voc__body"><strong>{issue.data.outcome?.summary ?? issue.data.closeNote ?? issue.data.issue.title}</strong></p>
          </div>
          {issue.data.decision && <div className="log-card"><div className="log-card__top"><span className="log-card__actor">결정</span></div>
            <p className="log-card__text">{issue.data.decision.description}</p></div>}
          <Link to={'/issues/' + id} className="btn btn--link">이슈 열기</Link>
        </>}
    </div>
  </section>
}

/** Design 6.3.4: before submission the drafter may add an agreement department or leave out an automatic one, with a reason. */
function LineEditor({ detail, value, onChange }: { detail: KnowledgeDraftDetail; value: LineAdjustments
  onChange: (next: LineAdjustments) => void }) {
  const line = useQuery({ queryKey: ['approval-line', detail.version.id], queryFn: ({ signal }) => knowledgeWorkspaceApi.approvalLine(detail, signal) })
  const [adding, setAdding] = useState('')
  if (line.isPending) return <LoadingState label="결재선 구성 확인 중" />
  if (line.isError) return <Notice tone="danger">{apiErrorMessage(line.error)}</Notice>
  const auto = line.data.agreements
  const excluded = new Set(value.exclude.map((item) => item.department_id))
  const added = new Set(value.add.map((item) => item.department_id))
  const candidates = line.data.departments.filter((item) => !added.has(item.id) && !auto.some((agree) => agree.id === item.id))
  const name = (id: string) => line.data.departments.find((item) => item.id === id)?.name ?? id
  return <fieldset className="stack line-editor">
    <legend className="field-label">결재선 (합의 → {line.data.finalDepartment.name ?? '소유 부서'} 최종 승인)</legend>
    {auto.length === 0 && value.add.length === 0 && <span className="card__meta">자동으로 붙는 합의 부서가 없습니다.</span>}
    {auto.map((item) => <div key={item.id} className="inspector-item">
      <label className="check-label"><input type="checkbox" checked={!excluded.has(item.id)}
        onChange={(event) => onChange({ ...value, exclude: event.target.checked
          ? value.exclude.filter((entry) => entry.department_id !== item.id)
          : [...value.exclude, { department_id: item.id, reason: '' }] })} />
        <span>{item.name} 합의 (협업 완료 부서)</span></label>
      {excluded.has(item.id) && <input className="text-input" aria-label={item.name + ' 제외 사유'} placeholder="제외 사유 (최종 승인자에게 표시)"
        value={value.exclude.find((entry) => entry.department_id === item.id)?.reason ?? ''}
        onChange={(event) => onChange({ ...value, exclude: value.exclude.map((entry) => entry.department_id === item.id
          ? { ...entry, reason: event.target.value } : entry) })} />}
    </div>)}
    {value.add.map((entry) => <div key={entry.department_id} className="inspector-item">
      <div className="row-between"><span>{name(entry.department_id)} 합의 (추가)</span>
        <Button size="sm" variant="ghost" onClick={() => onChange({ ...value, add: value.add.filter((item) => item.department_id !== entry.department_id) })}>빼기</Button></div>
      <input className="text-input" aria-label={name(entry.department_id) + ' 추가 사유'} placeholder="추가 사유" value={entry.reason}
        onChange={(event) => onChange({ ...value, add: value.add.map((item) => item.department_id === entry.department_id
          ? { ...item, reason: event.target.value } : item) })} />
    </div>)}
    {candidates.length > 0 && <div className="row-inline">
      <label htmlFor="line-add" className="sr-only">합의 부서 추가</label>
      <select id="line-add" className="select-input" value={adding} onChange={(event) => setAdding(event.target.value)}>
        <option value="">합의 부서 추가…</option>
        {candidates.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
      </select>
      <Button size="sm" disabled={!adding} onClick={() => { onChange({ ...value, add: [...value.add, { department_id: adding, reason: '' }] }); setAdding('') }}>추가</Button>
    </div>}
  </fieldset>
}

function ReviewDialog({ detail, command, onClose, onDone }: {
  detail: KnowledgeDraftDetail; command: ReviewDecision | 'SUBMIT' | 'WITHDRAW'; onClose: () => void; onDone: (message: string, decided: boolean) => void
}) {
  const [reason, setReason] = useState('')
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [adjustments, setAdjustments] = useState<LineAdjustments>({ add: [], exclude: [] })
  const attempt = useRef<{ reason: string; key: string } | null>(null)
  const label = command === 'WITHDRAW' ? '올림 회수' : command === 'SUBMIT' ? '지식 올리기'
    : command === 'APPROVE' && detail.approval?.kind === 'AGREE' ? '합의 승인' : decisionLabels[command]

  async function submit() {
    const text = reason.trim()
    if (pending || (command !== 'APPROVE' && !text)) return
    setPending(true)
    setError('')
    try {
      if (command === 'SUBMIT') {
        if ([...adjustments.add, ...adjustments.exclude].some((item) => !item.reason.trim())) {
          setError('합의 부서를 더하거나 뺀 사유를 입력해 주세요.')
          return
        }
        await knowledgeWorkspaceApi.submit(detail, text, adjustments)
        onDone('올렸습니다. 관련 부서 합의와 승인자 승인이 진행됩니다.', false)
      } else if (command === 'WITHDRAW') {
        await knowledgeWorkspaceApi.withdraw(detail, text)
        onDone('올림을 회수했습니다. 초안을 고쳐 다시 올릴 수 있습니다.', false)
      } else if (detail.approval) {
        if (attempt.current?.reason !== text) attempt.current = { reason: text, key: crypto.randomUUID() }
        const result = await knowledgeWorkspaceApi.decide(detail.approval, command, text, attempt.current.key)
        onDone(command === 'APPROVE' ? (result.job_id ? '게시했습니다. 검색 준비와 부서 전달을 요청했습니다.' : '합의 승인을 기록했습니다.')
          : command === 'RETURN' ? '보완 요청을 기록했습니다.' : '반려를 기록했습니다.', true)
      }
    } catch (failure) {
      setError(apiErrorMessage(failure, '결재, 근거 또는 권한 상태가 변경되었습니다. 상세를 다시 조회해 주세요.'))
    } finally {
      setPending(false)
    }
  }

  return <Dialog open title={label} onClose={() => { if (!pending) onClose() }}>
    <form className="form-stack" onSubmit={(event) => { event.preventDefault(); void submit() }}>
      {command === 'SUBMIT' && <p className="card__meta">관련 부서 합의가 필요한 경우 합의를 거쳐 소유 부서가 최종 승인합니다.
        게시 후 현재 열람 권한이 있는 소유 부서 구성원이 배포 대상입니다.</p>}
      {command === 'SUBMIT' && <LineEditor detail={detail} value={adjustments} onChange={setAdjustments} />}
      <FormField id="review-reason" label="사유" required={command !== 'APPROVE'}>
        {(props) => <Textarea {...props} value={reason} maxLength={2000} required={command !== 'APPROVE'}
          readOnly={pending} onChange={(event) => setReason(event.target.value)} />}
      </FormField>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions">
        <Button disabled={pending} onClick={onClose}>취소</Button>
        <Button type="submit" variant={command === 'REJECT' ? 'danger-solid' : 'primary'} busy={pending}>{label}</Button>
      </div>
    </form>
  </Dialog>
}

function DraftEditor({ detail, onSaved, onSubmit }: {
  detail: KnowledgeDraftDetail; onSaved: (body: string, rowVersion: number) => void; onSubmit?: () => void
}) {
  const [edit, setEdit] = useState<{ body: string; revision: number }>()
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const body = edit?.body ?? detail.body

  async function save() {
    const text = body.trim()
    if (!text || pending) return
    setPending(true)
    setMessage('')
    setError('')
    try {
      const { row_version } = await knowledgeDraftApi.edit({
        knowledge_id: detail.version.knowledgeId, version_id: detail.version.id,
        row_version: edit?.revision ?? detail.rowVersion,
      }, text)
      setEdit(undefined)
      onSaved(text, row_version)
      setMessage('초안 본문을 저장했습니다.')
    } catch (failure) {
      setError(apiErrorMessage(failure, '초안이 변경되었습니다. 내용을 다시 불러온 뒤 저장해 주세요.'))
    } finally {
      setPending(false)
    }
  }

  return <form className="stack" onSubmit={(event) => { event.preventDefault(); void save() }}>
    <FormField id="saved-draft-body" label="적용 조건 · 조치 순서 · 검증 결과" required>
      {(props) => <Textarea {...props} value={body} maxLength={100_000} readOnly={pending} rows={12}
        onChange={(event) => setEdit({ body: event.target.value, revision: edit?.revision ?? detail.rowVersion })} />}
    </FormField>
    {error && <Notice tone="danger" announce>{error}</Notice>}
    {message && <Notice tone="success" announce>{message}</Notice>}
    <div className="feedback-strip">
      <span className="feedback-strip__text">AI 초안은 사람이 확인·편집해 올려야 승인 단계로 넘어갑니다.</span>
      <div className="row-inline">
        {edit && <Button disabled={pending} onClick={() => { setEdit(undefined); setError(''); setMessage('') }}>되돌리기</Button>}
        <Button type="submit" busy={pending} disabled={!body.trim() || !edit}>임시 저장</Button>
        {onSubmit && <Button variant="primary" disabled={Boolean(edit) || pending} onClick={onSubmit}>올리기</Button>}
      </div>
    </div>
  </form>
}

/** The AI original stays as the model wrote it; the body above is the version people edit. */
function AiOriginal({ draft }: { draft: AiDraft }) {
  if (draft.status === 'FAILED') {
    return <section className="card" aria-label="AI 초안">
      <div className="card__body"><span className="card__meta">AI 초안 생성에 실패해 이슈 기록으로 틀만 만들었습니다. 내용을 직접 써 주세요. ({draft.error_code ?? '원인 미상'})</span></div>
    </section>
  }
  return <section className="card" aria-labelledby="ai-original">
    <div className="card__head">
      <h2 id="ai-original" className="card__title">AI 원안</h2>
      <span className="card__meta">{draft.edited ? '사람이 고친 본문이 있습니다' : '아직 고치지 않았습니다'} · {draft.model ?? 'AI'} · {draft.prompt}</span>
    </div>
    <details className="card__body">
      <summary>AI가 처음 쓴 내용 보기</summary>
      {draft.title && <p><strong>{draft.title}</strong></p>}
      <KnowledgeBody text={draft.body ?? ''} />
    </details>
  </section>
}
