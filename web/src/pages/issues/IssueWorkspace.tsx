// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
// [S030] 2026-11-29 실제 Core 연동 점검에서 찾은 화면 문제 수정
// [S033] 2026-11-30 종결 이슈에서 지식으로 다시 남기기
// [S076] 2026-12-28 VOC 처리 도우미 패널(처리 화면)
import { useQuery } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Dialog } from '../../common/components/Dialog'
import { Chip, Notice } from '../../common/components/Feedback'
import { Tabs } from '../../common/components/Tabs'
import { formatDateTime } from '../../common/utils/dateTime'
import { issueApi } from '../../features/issue/api/issueApi'
import type { IssueClose, IssueDetail, IssueLink, LinkType } from '../../features/issue/api/issueApi'
import { IssueDecisionDialog } from '../../features/issue/components/IssueDecisionDialog'
import { IssueHandlerDialog } from '../../features/issue/components/IssueHandlerDialog'
import { IssueKnowledgeDialog } from '../../features/issue/components/IssueKnowledgeDialog'
import { AssistantPanel } from '../../features/issue/components/AssistantPanel'
import { IssueChip, StageTrack } from '../../features/issue/components/IssueParts'
import { IssueRawDialog } from '../../features/issue/components/IssueRawDialog'
import { ReceivedTasks, RequestedTasks } from '../../features/issue/components/IssueTaskPanels'
import {
  closeTypeLabel, issueCode, linkLabel, optionLabel, typeOptions, urgencyOptions, useIssueQueue, useRefreshIssues, useSimilarIssues,
} from '../../features/issue/model/issue'
import { departmentInboxApi } from '../../features/knowledge/api/departmentInboxApi'
import type { Session } from '../../features/session/api/sessionApi'
import { workspaceKey } from '../../features/session/model/session'

type Dialogs = 'raw' | 'decision' | 'handler' | 'knowledge' | 'link' | null

/**
 * The same issue after triage (design 04 처리 중, 05 관련 부서 보기, 06 종결): document stream on the left, docked
 * properties inspector on the right. Only the main department (canDecide) sees the closure area.
 */
export function IssueWorkspace({ session, detail }: { session: Session; detail: IssueDetail }) {
  const [search] = useSearchParams()
  const [tab, setTab] = useState(search.get('task') ? 'collab' : 'process')
  const [dialog, setDialog] = useState<Dialogs>(null)
  const refresh = useRefreshIssues(session)
  const issue = detail.issue
  const closed = issue.state === 'CLOSED'
  const main = detail.canDecide
  const done = () => { setDialog(null); void refresh() }

  const subline = closed
    ? detail.knowledgeRequested ? '종결 › 지식으로 남기기 선택 · 초안을 확인해 올리면 합의와 승인이 진행됩니다.'
      : '종결 › ' + (closeTypeLabel[issue.closeType ?? ''] ?? (issue.closedReason === 'DUPLICATE' ? '중복 종결' : '종결'))
    : detail.pendingTasks ? '처리 › 관련 부서 협업 회신 대기 중' : '처리 › 처리 결과를 기록하고 종결합니다.'

  const process = <>
    <div className="refined-voc">
      <div className="refined-voc__meta">
        <Chip tone="neutral">정제문 (개인정보 가림)</Chip>
        <span className="confirmed-stamp">사람 확정 · {optionLabel(typeOptions, detail.type)} · 긴급도 {optionLabel(urgencyOptions, detail.urgency)}</span>
      </div>
      <p className="refined-voc__body">{detail.cleanText ?? '정제문이 없습니다.'}</p>
    </div>
    {(detail.decision || detail.outcome) && <ol className="log-list" aria-label="처리 기록">
      {detail.decision && <li className="log-card">
        <div className="log-card__top"><span className="log-card__actor">메인 부서 결정</span>
          <span className="log-card__time">{formatDateTime(detail.decision.decidedAt)}</span></div>
        <p className="log-card__text">{detail.decision.description}</p>
        <span className="card__meta">사유: {detail.decision.reason}</span>
      </li>}
      {detail.outcome && !closed && <li className="log-card">
        <div className="log-card__top"><span className="log-card__actor">처리 결과 · {outcomeLabel[detail.outcome.result] ?? detail.outcome.result}</span></div>
        <p className="log-card__text">{detail.outcome.summary}</p>
      </li>}
    </ol>}
    {main && !closed && <div className="row-inline">
      <Button size="sm" onClick={() => setDialog('decision')}>{detail.decision ? '결정 수정' : '처리 결정 기록'}</Button>
    </div>}
    {!main && !closed && <section className="card" aria-labelledby="my-tasks">
      <div className="card__head"><h2 id="my-tasks" className="card__title">우리 부서가 받은 협업 요청</h2>
        <span className="card__meta">종결은 메인 부서만 할 수 있습니다.</span></div>
      <div className="card__body"><ReceivedTasks session={session} issueId={issue.id} /></div>
    </section>}
    {main && !closed && <AssistantPanel session={session} issueId={issue.id} />}
    {main && !closed && <ClosureForm session={session} detail={detail} />}
    {closed && <ClosedSummary detail={detail} onKnowledge={() => setDialog('knowledge')} />}
  </>

  return <main className="inspector-layout">
    <section className="issue-stream" aria-labelledby="issue-title">
      <div className="row-between">
        <div className="issue-head-compact">
          <div className="issue-breadcrumb">
            <Link to="/issues">VOC 이슈</Link>
            <span aria-hidden="true">/</span>
            <span className="code-id">{issueCode(issue.issueNo)}</span>
            <IssueChip issue={issue} />
            {!main && !closed && <Chip tone="rel">관련 부서 보기</Chip>}
            {issue.synthetic && <Chip tone="demo">포트폴리오 시연용 가상 VOC</Chip>}
          </div>
          <h1 id="issue-title" className="page-h1">{issue.title ?? '이슈'}</h1>
        </div>
        {detail.canReadRaw && <Button size="sm" onClick={() => setDialog('raw')}>원문 보기</Button>}
      </div>
      <StageTrack state={issue.state} knowledge={detail.knowledgeRequested || !closed} subline={subline} />
      <Tabs label="이슈 상세 탭" selected={tab} onSelect={setTab} tabs={[
        { id: 'process', label: '처리', content: process },
        { id: 'collab', label: '협업', content: <>
          {(main || closed) && <RequestedTasks session={session} issueId={issue.id} closed={closed} />}
          {!main && <ReceivedTasks session={session} issueId={issue.id} />}
        </> },
        { id: 'history', label: '연결·근거·기록', content: <History detail={detail} /> },
      ]} />
    </section>
    <aside className="properties-rail" aria-label="이슈 속성 및 연결 정보">
      <section className="prop-section" aria-labelledby="prop-meta">
        <div className="prop-section__head">
          <h2 id="prop-meta" className="prop-section__title">이슈 속성</h2>
          {main && !closed && <Button size="sm" variant="ghost" onClick={() => setDialog('handler')}>담당자 변경</Button>}
        </div>
        <dl className="prop-dl">
          <dt>상태</dt><dd><IssueChip issue={issue} /></dd>
          <dt>메인 부서</dt><dd>{detail.department ?? '-'}</dd>
          <dt>유형</dt><dd>{optionLabel(typeOptions, detail.type)}</dd>
          <dt>긴급도</dt><dd>{optionLabel(urgencyOptions, detail.urgency)}</dd>
          <dt>접수</dt><dd>{formatDateTime(issue.receivedAt)}{issue.channel ? ' · ' + issue.channel : ''}</dd>
          <dt>지식화</dt><dd>{detail.knowledgeRequested ? <Chip tone="ai">지식으로 남김</Chip> : '선택 안 함'}</dd>
        </dl>
      </section>
      <LinksSection session={session} detail={detail} onAdd={() => setDialog('link')} />
      {!closed && <SimilarSection session={session} detail={detail} />}
    </aside>
    {dialog === 'raw' && <IssueRawDialog id={issue.id} onClose={() => setDialog(null)} />}
    {dialog === 'decision' && <IssueDecisionDialog session={session} detail={detail} onClose={() => setDialog(null)} onDone={done} />}
    {dialog === 'handler' && <IssueHandlerDialog session={session} detail={detail} onClose={() => setDialog(null)} onDone={done} />}
    {dialog === 'knowledge' && <IssueKnowledgeDialog session={session} detail={detail} close={done} />}
    {dialog === 'link' && <LinkDialog session={session} detail={detail} onClose={() => setDialog(null)} onDone={done} />}
  </main>
}

const outcomeLabel: Record<string, string> = { SUCCESS: '해결', PARTIAL: '일부 해결', FAIL: '해결 못 함', NO_ACTION: '조치 없음' }

type CloseChoice = 'AI_REFERENCE' | 'RESOLVED' | 'DUPLICATE' | 'NO_REPLY_NEEDED'
const closeChoices: [CloseChoice, string][] = [
  ['AI_REFERENCE', 'AI 지식 참조'], ['RESOLVED', '일반 종결'], ['DUPLICATE', '중복'], ['NO_REPLY_NEEDED', '종료'],
]

function ClosureForm({ session, detail }: { session: Session; detail: IssueDetail }) {
  const refresh = useRefreshIssues(session)
  const queue = useIssueQueue(session)
  const [choice, setChoice] = useState<CloseChoice>('RESOLVED')
  const [summary, setSummary] = useState(detail.outcome?.summary ?? '')
  const [result, setResult] = useState('SUCCESS')
  const [note, setNote] = useState('')
  const [target, setTarget] = useState('')
  const [knowledge, setKnowledge] = useState(detail.knowledgeRequested)
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const key = useRef<{ signature: string; value: string } | null>(null)
  const published = useQuery({ queryKey: [...workspaceKey(session), 'department-inbox', 'close-reference'],
    queryFn: ({ signal }) => departmentInboxApi.list(null, signal), enabled: choice === 'AI_REFERENCE' })
  const issue = detail.issue
  const targets = (queue.data?.pages.flatMap((page) => page.items) ?? [])
    .filter((row) => row.id !== issue.id && row.closedReason !== 'DUPLICATE')
  const allowKnowledge = choice === 'RESOLVED' || choice === 'NO_REPLY_NEEDED'

  function body(): IssueClose | string {
    const base = { keep_as_knowledge: allowKnowledge && knowledge, expected_version: detail.rowVersion }
    if (choice === 'RESOLVED') {
      if (!detail.decision) return '일반 종결 전에 처리 결정을 먼저 기록해 주세요.'
      if (!summary.trim()) return '처리 결과를 입력해 주세요.'
      return { ...base, close_type: 'RESOLVED', outcome: { result, summary: summary.trim() } }
    }
    if (choice === 'NO_REPLY_NEEDED') {
      if (!note.trim()) return '종료 사유를 입력해 주세요.'
      return { ...base, close_type: 'NO_REPLY_NEEDED', close_note: note.trim() }
    }
    if (!target) return choice === 'AI_REFERENCE' ? '참조한 게시 지식을 골라 주세요.' : '대표 이슈를 골라 주세요.'
    if (!note.trim()) return choice === 'AI_REFERENCE' ? '참조 사유를 입력해 주세요.' : '중복 사유를 입력해 주세요.'
    return { ...base, close_type: 'AI_REFERENCE', applied_reference: { knowledge_version_id: target, reason: note.trim() } }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const value = body()
    if (typeof value === 'string') { setError(value); return }
    const signature = choice + JSON.stringify(value) + target
    if (key.current?.signature !== signature) key.current = { signature, value: crypto.randomUUID() }
    setPending(true); setError('')
    try {
      if (choice === 'DUPLICATE') await issueApi.duplicate(issue.id, target, note.trim(), detail.rowVersion, key.current.value)
      else await issueApi.close(issue.id, value, key.current.value)
      await refresh()
    } catch (failure) {
      setError(apiErrorMessage(failure, '이슈 상태가 바뀌었습니다. 다시 확인해 주세요.'))
    } finally { setPending(false) }
  }

  return <form className="decision-card" onSubmit={submit} aria-labelledby="closure-title" noValidate>
    <div className="row-between">
      <h2 id="closure-title" className="card__title">종결 영역</h2>
      <span className="card__meta">메인 부서({detail.department ?? '-'})만 종결 가능</span>
    </div>
    <div className="field-group">
      <span className="field-label" id="close-type-label">종결 유형</span>
      <div className="type-grid" role="radiogroup" aria-labelledby="close-type-label">
        {closeChoices.map(([value, label]) => <label key={value} className={'type-option' + (choice === value ? ' is-selected' : '')}>
          <input type="radio" name="closeType" value={value} checked={choice === value}
            onChange={() => { setChoice(value); setTarget(''); setError('') }} /><span>{label}</span>
        </label>)}
      </div>
    </div>
    {choice === 'RESOLVED' && <>
      {!detail.decision && <Notice tone="warning">
        일반 종결은 위의 [처리 결정 기록]으로 결정을 남긴 뒤에 할 수 있습니다.</Notice>}
      <div className="field-group">
        <label htmlFor="result-input" className="field-label">처리 결과<span className="field-req" aria-hidden="true">*</span></label>
        <input id="result-input" className="text-input" value={summary} maxLength={20_000}
          onChange={(event) => setSummary(event.target.value)} placeholder="예: 검색 시간이 8초에서 2초로 줄었습니다." />
      </div>
      <div className="field-group">
        <label htmlFor="result-kind" className="field-label">해결 여부</label>
        <select id="result-kind" className="select-input" value={result} onChange={(event) => setResult(event.target.value)}>
          <option value="SUCCESS">해결</option><option value="PARTIAL">일부 해결</option><option value="FAIL">해결 못 함</option>
        </select>
      </div>
    </>}
    {choice === 'AI_REFERENCE' && <div className="field-group">
      <label htmlFor="close-reference" className="field-label">참조한 게시 지식<span className="field-req" aria-hidden="true">*</span></label>
      <select id="close-reference" className="select-input" value={target} onChange={(event) => setTarget(event.target.value)}>
        <option value="">선택</option>
        {published.data?.items.map((item) => <option key={item.id} value={item.versionId}>{item.title} v{item.versionNumber}</option>)}
      </select>
    </div>}
    {choice === 'DUPLICATE' && <div className="field-group">
      <label htmlFor="close-target" className="field-label">대표 이슈<span className="field-req" aria-hidden="true">*</span></label>
      <select id="close-target" className="select-input" value={target} onChange={(event) => setTarget(event.target.value)}>
        <option value="">선택</option>
        {targets.map((row) => <option key={row.id} value={row.id}>{issueCode(row.issueNo)} · {row.title}</option>)}
      </select>
    </div>}
    {choice !== 'RESOLVED' && <div className="field-group">
      <label htmlFor="close-note" className="field-label">
        {choice === 'AI_REFERENCE' ? '참조 사유' : choice === 'DUPLICATE' ? '중복 사유' : '종료 사유'}
        <span className="field-req" aria-hidden="true">*</span></label>
      <input id="close-note" className="text-input" value={note} maxLength={2000} onChange={(event) => setNote(event.target.value)} />
    </div>}
    <div className="knowledge-bar">
      <label className="check-label">
        <input type="checkbox" checked={allowKnowledge && knowledge} disabled={!allowKnowledge}
          onChange={(event) => setKnowledge(event.target.checked)} />
        <span>지식으로 남기기</span>
      </label>
      <span className="route-note">{allowKnowledge ? '올림 → 합의(관련 부서) → 승인·게시'
        : choice === 'DUPLICATE' ? '중복 이슈는 대표 이슈에서 지식화합니다.' : '이미 게시된 지식을 참조한 종결입니다.'}</span>
    </div>
    {error && <Notice tone="danger" announce>{error}</Notice>}
    <div className="row-between">
      <span className="card__meta">{detail.pendingTasks ? '필수 협업 요청의 회신이나 취소를 기다리는 중이라 아직 종결할 수 없습니다.'
        : allowKnowledge && knowledge ? '종결 후 처리 결과로 지식 초안을 만들고, 담당자가 검토해 올립니다.'
        : '종결하면 이 이슈는 읽기 전용이 됩니다.'}</span>
      <Button type="submit" variant="primary" busy={pending} disabled={detail.pendingTasks && choice !== 'DUPLICATE'}>종결</Button>
    </div>
  </form>
}

function ClosedSummary({ detail, onKnowledge }: { detail: IssueDetail; onKnowledge: () => void }) {
  const issue = detail.issue
  const duplicates = detail.links.filter((link) => link.type === 'DUPLICATE_OF' && link.direction === 'IN')
  const representative = detail.links.find((link) => link.type === 'DUPLICATE_OF' && link.direction === 'OUT')
  return <>
    <section className="card" aria-labelledby="result-summary-heading">
      <div className="card__head">
        <h2 id="result-summary-heading" className="card__title">확정된 종결 결과</h2>
        <span className="confirmed-stamp">사람 확정</span>
      </div>
      <div className="card__body stack">
        <div className="row-inline">
          <Chip tone="neutral">종결 유형: {issue.closedReason === 'DUPLICATE' ? '중복' : closeTypeLabel[issue.closeType ?? ''] ?? '종결'}</Chip>
          {duplicates.length > 0 && <Chip tone="success">중복 이슈 {duplicates.map((link) => issueCode(link.issueNo)).join(', ')} 함께 종결</Chip>}
        </div>
        {representative && <p className="refined-voc__body">대표 이슈 <Link to={'/issues/' + representative.issueId}>
          {issueCode(representative.issueNo)}</Link>의 중복으로 종결했습니다.</p>}
        {detail.outcome && <p className="refined-voc__body"><strong>처리 결과:</strong> {detail.outcome.summary}</p>}
        {detail.closeNote && <p className="card__meta">{detail.closeNote}</p>}
      </div>
    </section>
    {detail.knowledgeRequested && <section className="decision-card" aria-labelledby="kn-tail-heading">
      <div className="row-between">
        <div className="row-inline"><Chip tone="ai">AI 초안</Chip>
          <h2 id="kn-tail-heading" className="card__title">{issue.title} 지식 초안</h2></div>
        <Chip tone="warning">초안 확인 대기</Chip>
      </div>
      <div className="approval-route" aria-label="지식 승인 경로">
        <span className="route-node route-node--active">1. 올림</span><span aria-hidden="true">→</span>
        <span className="route-node">2. 합의 (관련 부서)</span><span aria-hidden="true">→</span>
        <span className="route-node">3. 승인·게시</span><span aria-hidden="true">→</span>
        <span className="route-node">4. 공유 (부서 지식함)</span>
      </div>
      <div className="row-between">
        <span className="card__meta">초안은 사람이 확인·편집해 올려야 승인 단계로 넘어갑니다.</span>
        {detail.canDraftKnowledge ? <Button variant="primary" onClick={onKnowledge}>초안 확인하고 올리기</Button>
          : <Link to="/knowledge" className="btn btn--secondary">지식 승인에서 보기</Link>}
      </div>
    </section>}
    {!detail.knowledgeRequested && detail.canDraftKnowledge && issue.closedReason !== 'DUPLICATE'
      && <section className="decision-card" aria-labelledby="kn-again-heading">
      <div className="row-between">
        <h2 id="kn-again-heading" className="card__title">지식으로 남기기</h2>
        <span className="card__meta">종결할 때 고르지 않았거나 반려된 지식화를 다시 요청합니다.</span>
      </div>
      <div className="row-between">
        <span className="card__meta">초안을 확인해 올리면 관련 부서 합의와 승인자 승인이 다시 진행됩니다.</span>
        <Button variant="primary" onClick={onKnowledge}>지식으로 남기기</Button>
      </div>
    </section>}
  </>
}

function History({ detail }: { detail: IssueDetail }) {
  return <ol className="log-list" aria-label="연결·근거·기록">
    <li className="log-card"><div className="log-card__top"><span className="log-card__actor">접수</span>
      <span className="log-card__time">{formatDateTime(detail.issue.receivedAt)}</span></div>
      <p className="log-card__text">{detail.issue.channel ?? '채널 미상'}으로 접수된 VOC입니다.</p></li>
    {detail.links.map((link) => <li key={link.id} className="log-card">
      <div className="log-card__top"><span className="log-card__actor">이슈 연결 · {linkLabel[link.type][0]}</span></div>
      <p className="log-card__text">{issueCode(link.issueNo)} {link.title}{link.note ? ' · ' + link.note : ''}</p></li>)}
    {detail.decision && <li className="log-card"><div className="log-card__top"><span className="log-card__actor">결정</span>
      <span className="log-card__time">{formatDateTime(detail.decision.decidedAt)}</span></div>
      <p className="log-card__text">{detail.decision.description}</p></li>}
  </ol>
}

function SimilarSection({ session, detail }: { session: Session; detail: IssueDetail }) {
  const linked = new Set(detail.links.map((link) => link.issueId))
  const similar = useSimilarIssues(session, detail.issue.id)
  const rows = (similar.data ?? []).filter(({ issue }) => !linked.has(issue.id))
  return <section className="prop-section" aria-labelledby="prop-similar">
    <div className="prop-section__head">
      <h2 id="prop-similar" className="prop-section__title">비슷한 이슈</h2>
      <span className="card__meta">연결은 사람이 판단</span>
    </div>
    {similar.isPending ? <p className="card__meta">찾는 중</p> : rows.length ? <ul className="inspector-list">{rows.map(({ issue, level }) =>
      <li key={issue.id} className="inspector-item">
        <div className="inspector-item__head">
          <span className="code-id">{issueCode(issue.issueNo)}</span>
          <IssueChip issue={issue} />
          {level === 'HIGH' && <Chip tone="warning">많이 비슷함</Chip>}
        </div>
        <Link to={'/issues/' + issue.id} className="inspector-item__title">{issue.title ?? '이슈'}</Link>
      </li>)}</ul> : <p className="card__meta">비슷한 이슈가 없습니다.</p>}
  </section>
}

function LinksSection({ session, detail, onAdd }: { session: Session; detail: IssueDetail; onAdd: () => void }) {
  const refresh = useRefreshIssues(session)
  const [error, setError] = useState('')
  async function remove(link: IssueLink) {
    const reason = window.prompt(issueCode(link.issueNo) + ' 연결을 해제하는 사유를 입력해 주세요.')
    if (!reason?.trim()) return
    try { await issueApi.unlink(detail.issue.id, link.id, reason.trim()); await refresh() }
    catch (failure) { setError(apiErrorMessage(failure)) }
  }
  return <section className="prop-section" aria-labelledby="prop-links">
    <div className="prop-section__head">
      <h2 id="prop-links" className="prop-section__title">이슈 연결 ({detail.links.length})</h2>
      {detail.canLink && <Button size="sm" onClick={onAdd}>이슈 연결</Button>}
    </div>
    {detail.links.length ? <ul className="inspector-list">{detail.links.map((link) => {
      const [label, tone] = linkLabel[link.type]
      return <li key={link.id} className="inspector-item">
        <div className="inspector-item__head">
          <Chip tone={tone}>{label}{link.direction === 'IN' ? ' (받음)' : ''}</Chip>
          <span className="code-id">{issueCode(link.issueNo)}</span>
          <IssueChip issue={{ state: link.state, closedReason: null }} />
        </div>
        <Link to={'/issues/' + link.issueId} className="inspector-item__title">{link.title ?? '이슈'}</Link>
        {detail.canLink && link.type !== 'DUPLICATE_OF' && <div>
          <Button size="sm" variant="ghost" onClick={() => void remove(link)}>연결 해제</Button></div>}
      </li>
    })}</ul> : <p className="card__meta">연결된 이슈가 없습니다.</p>}
    {error && <Notice tone="danger" announce>{error}</Notice>}
  </section>
}

function LinkDialog({ session, detail, onClose, onDone }: { session: Session; detail: IssueDetail; onClose: () => void; onDone: () => void }) {
  const queue = useIssueQueue(session)
  const [target, setTarget] = useState('')
  const [type, setType] = useState<Exclude<LinkType, 'DUPLICATE_OF'>>('RELATES_TO')
  const [note, setNote] = useState('')
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const linked = new Set(detail.links.map((link) => link.issueId))
  const rows = (queue.data?.pages.flatMap((page) => page.items) ?? []).filter((row) => row.id !== detail.issue.id && !linked.has(row.id))
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!target) { setError('연결할 이슈를 골라 주세요.'); return }
    setPending(true); setError('')
    try { await issueApi.link(detail.issue.id, target, type, note.trim() || undefined); onDone() }
    catch (failure) { setError(apiErrorMessage(failure)) } finally { setPending(false) }
  }
  return <Dialog open title="이슈 연결" onClose={onClose}>
    <form className="form-stack" onSubmit={submit} noValidate>
      <div className="field-group">
        <label htmlFor="link-target" className="field-label">연결할 이슈<span className="field-req" aria-hidden="true">*</span></label>
        <select id="link-target" className="select-input" value={target} onChange={(event) => setTarget(event.target.value)}>
          <option value="">선택</option>
          {rows.map((row) => <option key={row.id} value={row.id}>{issueCode(row.issueNo)} · {row.title}</option>)}
        </select>
      </div>
      <div className="field-group">
        <label htmlFor="link-type" className="field-label">연결 유형</label>
        <select id="link-type" className="select-input" value={type} onChange={(event) => setType(event.target.value as typeof type)}>
          <option value="RELATES_TO">관련</option><option value="BLOCKS">선행 (이 이슈가 막고 있음)</option>
          <option value="CAUSED_BY">원인 (이 이슈의 원인)</option>
        </select>
      </div>
      <div className="field-group">
        <label htmlFor="link-note" className="field-label">메모</label>
        <input id="link-note" className="text-input" value={note} maxLength={2000} onChange={(event) => setNote(event.target.value)} />
      </div>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions">
        <Button onClick={onClose}>취소</Button>
        <Button type="submit" variant="primary" busy={pending}>연결</Button>
      </div>
    </form>
  </Dialog>
}
