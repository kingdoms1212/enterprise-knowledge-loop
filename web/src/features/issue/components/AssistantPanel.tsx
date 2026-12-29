// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미 패널: 단계 기록, 제안 전·후 값, 승인·거절
// [S083] 2026-12-30 관계 따라가기 도구 이름 표시
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Chip, Notice } from '../../../common/components/Feedback'
import type { Session } from '../../session/api/sessionApi'
import { assistantApi } from '../api/assistantApi'
import type { AssistantProposal, AssistantRun, AssistantStep } from '../api/assistantApi'
import { issueKey, useRefreshIssues } from '../model/issue'

const toolLabel: Record<string, string> = { search: '문서·지식 검색', similar_issues: '비슷한 지난 VOC', open_issue: '지난 VOC 처리 기록', follow_relation: '관계 따라가기' }
const kindLabel: Record<string, string> = { DECISION: '처리 방향 초안', KNOWLEDGE: '지식으로 남기기', TRIAGE: '분류' }
const stateLabel: Record<string, string> = {
  PROPOSED: '제안 있음', NO_PROPOSAL: '제안 없음', STOPPED: '멈춤', FAILED: '실패', RUNNING: '실행 중',
}
const stopLabel: Record<string, string> = {
  REPEATED: '같은 요청 반복', MAX_STEPS: '최대 6단계', TIMEOUT: '시간 초과', POLICY_CHANGED: '권한 변경',
  SESSION_CHANGED: '업무 소속·세션 변경', RATE_LIMITED: '질의 횟수 제한', INVALID_PROPOSAL: '근거 없는 제안',
  ISSUE_NOT_READABLE: '이슈를 볼 수 없음', AI_UNAVAILABLE: 'AI 서비스 연결 실패', AI_TIMEOUT: 'AI 응답 시간 초과',
  AI_INVALID_RESPONSE: 'AI 답 형식 오류', ABANDONED: '중단됨',
}
const fieldLabel: Record<string, string> = {
  decision: '결정', reason: '사유', knowledge_requested: '지식화', type: '유형', urgency: '긴급도', department: '메인 부서',
}

/**
 * The assistant only proposes. Every tool ran with this person's own permissions, and nothing changes until they
 * approve; the approval runs the same API as the screen's own buttons.
 */
export function AssistantPanel({ session, issueId }: { session: Session; issueId: string }) {
  const key = [...issueKey(session), 'assistant', issueId]
  const runs = useQuery({ queryKey: key, queryFn: ({ signal }) => assistantApi.runs(issueId, signal) })
  const refresh = useRefreshIssues(session)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  if (!runs.data?.enabled) return null
  const latest = runs.data.runs[0]

  async function act(command: () => Promise<unknown>) {
    setBusy(true)
    setError('')
    try { await command() } catch (failure) { setError(apiErrorMessage(failure, '이슈가 그 사이 바뀌었습니다. 다시 실행해 주세요.')) }
    finally { setBusy(false); await refresh() }
  }

  return <section className="card" aria-labelledby="assistant-heading">
    <div className="card__head">
      <h2 id="assistant-heading" className="card__title">VOC 처리 도우미</h2>
      <span className="card__meta">내 권한으로 찾아보고 제안만 합니다 · 승인해야 반영</span>
    </div>
    <div className="card__body stack">
      <div className="row-inline">
        <Button size="sm" variant="primary" busy={busy} busyLabel="도우미 실행 중…" onClick={() => void act(() => assistantApi.run(issueId))}>
          {latest ? '다시 실행' : '도우미 실행'}</Button>
        {latest && <Chip tone={latest.state === 'PROPOSED' ? 'ai' : latest.state === 'FAILED' ? 'danger' : 'neutral'}>
          {stateLabel[latest.state] ?? latest.state}{latest.stop_reason ? ' · ' + (stopLabel[latest.stop_reason] ?? latest.stop_reason) : ''}</Chip>}
      </div>
      {latest && <RunSteps run={latest} />}
      {latest?.proposal && <ProposalCard proposal={latest.proposal} busy={busy}
        onApprove={() => act(() => assistantApi.approve(latest.proposal!.id, latest.proposal!.kind === 'TRIAGE' ? session.accountId : undefined))}
        onReject={(reason) => act(() => assistantApi.reject(latest.proposal!.id, reason))} />}
      {error && <Notice tone="danger" announce>{error}</Notice>}
    </div>
  </section>
}

function RunSteps({ run }: { run: AssistantRun }) {
  return <ol className="log-list" aria-label="도우미 단계 기록">
    {run.history.map((step) => <li key={step.step} className="log-card">
      <div className="log-card__top"><span className="log-card__actor">{step.step}단계 · {stepTitle(step)}</span>
        <span className="log-card__time">{(step.latency_ms / 1000).toFixed(1)}초</span></div>
      {step.argument && <p className="log-card__text">검색어: {step.argument}</p>}
      {step.results.length > 0 && <ul className="inspector-list">{step.results.map((result) =>
        <li key={result.key} className="card__meta">[{result.key}] {result.title ?? '지금은 볼 수 없는 자료'}</li>)}</ul>}
      {step.flags.includes('INJECTION_SUSPECTED') && <Chip tone="warning">지시처럼 보이는 문장 있음</Chip>}
      {step.flags.includes('URGENT_HELD') && <Chip tone="warning">긴급 여부는 사람이 판단(도우미는 높음까지만 제안)</Chip>}
    </li>)}
  </ol>
}

function stepTitle(step: AssistantStep) {
  if (step.kind === 'TOOL') return (toolLabel[step.tool ?? ''] ?? step.tool) + ' · ' + outcomeText(step.outcome)
  if (step.kind === 'FINAL') return '최종 답 · ' + (kindLabel[step.outcome] ?? '제안 없음')
  if (step.kind === 'STOP') return '멈춤 · ' + (stopLabel[step.outcome] ?? step.outcome)
  return '오류 · ' + (stopLabel[step.outcome] ?? step.outcome)
}

function outcomeText(outcome: string) {
  return ({ OK: '결과 있음', EMPTY: '결과 없음', NOT_FOUND: '볼 수 없음', INVALID_ARGUMENT: '허용되지 않은 요청' } as Record<string, string>)[outcome]
    ?? stopLabel[outcome] ?? outcome
}

function ProposalCard({ proposal, busy, onApprove, onReject }: {
  proposal: AssistantProposal; busy: boolean; onApprove: () => void; onReject: (reason: string) => void
}) {
  const fields = Object.keys(proposal.after).filter((field) => field in fieldLabel)
  function reject() {
    const reason = window.prompt('제안을 거절하는 사유를 입력해 주세요.')
    if (reason?.trim()) onReject(reason.trim())
  }
  return <div className="decision-card" aria-label="도우미 제안">
    <div className="row-between"><strong>제안 · {kindLabel[proposal.kind]}</strong>
      <Chip tone={proposal.state === 'PROPOSED' ? 'ai' : proposal.state === 'APPROVED' ? 'success' : 'neutral'}>
        {({ PROPOSED: '승인 대기', APPROVED: '승인됨', REJECTED: '거절됨', STALE: '이슈가 바뀌어 만료' } as Record<string, string>)[proposal.state]}</Chip></div>
    <table className="compare-table">
      <thead><tr><th scope="col">항목</th><th scope="col">지금</th><th scope="col" className="col-ai">승인하면</th></tr></thead>
      <tbody>{fields.map((field) => <tr key={field}><td><strong>{fieldLabel[field]}</strong></td>
        <td>{show(proposal.before[field])}</td><td>{show(proposal.after[field])}</td></tr>)}</tbody>
    </table>
    <p className="card__meta">이유: {proposal.reason}</p>
    {proposal.evidence.length > 0 && <p className="card__meta">근거: {proposal.evidence.map((item) =>
      '[' + item.key + '] ' + (item.title ?? '지금은 볼 수 없는 자료')).join(', ')}</p>}
    {proposal.state === 'PROPOSED' && <div className="row-inline">
      <Button size="sm" variant="primary" busy={busy} onClick={onApprove}>승인하고 반영</Button>
      <Button size="sm" variant="ghost" disabled={busy} onClick={reject}>거절</Button>
    </div>}
  </div>
}

function show(value: unknown) {
  if (value === null || value === undefined || value === '') return '-'
  if (typeof value === 'boolean') return value ? '예' : '아니요'
  return String(value)
}
