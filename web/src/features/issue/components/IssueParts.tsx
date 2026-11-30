// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { Chip } from '../../../common/components/Feedback'
import type { IssueRow, IssueState } from '../api/issueApi'
import { issueStatus, stageIndex } from '../model/issue'

export function IssueChip({ issue }: { issue: Pick<IssueRow, 'state' | 'closedReason'> }) {
  const [label, tone] = issueStatus(issue)
  return <Chip tone={tone}>{label}</Chip>
}

const stages = ['접수·분류', '처리', '종결'] as const

/** Three dots of the ledger table (design `.mini-stage`). */
export function MiniStage({ issue }: { issue: Pick<IssueRow, 'state' | 'closedReason'> }) {
  const current = stageIndex(issue.state)
  const closed = issue.state === 'CLOSED'
  return <span className="mini-stage" aria-label={'3단계 중 ' + stages[current] + ' 단계'}>
    {stages.map((stage, index) => <span key={stage} aria-hidden="true" className={'mini-dot'
      + (index < current || closed ? ' mini-dot--done' : index === current ? ' mini-dot--current' : '')} />)}
    <IssueChip issue={issue} />
  </span>
}

/** Three-step progress with the knowledge tail (design `.stage-track`). */
export function StageTrack({ state, knowledge, subline }: { state: IssueState; knowledge: boolean; subline: string }) {
  const current = stageIndex(state)
  const closed = state === 'CLOSED'
  return <div className="stage-track" aria-label="이슈 진행 표시">
    <div className="stage-nodes">
      {stages.map((stage, index) => {
        const done = index < current || (closed && index === 2)
        const active = index === current && !closed
        return <span key={stage} className="row-inline">
          {index > 0 && <span aria-hidden="true">→</span>}
          <span className={'stage-pill' + (done ? ' stage-pill--done' : active ? ' stage-pill--active' : '')}
            aria-current={active ? 'step' : undefined}>{done ? '✓ ' : active ? '● ' : ''}{stage}</span>
        </span>
      })}
      {knowledge && <>
        <span aria-hidden="true">→</span>
        <span className={'stage-tail-pill' + (closed ? ' stage-tail-pill--active' : '')}>지식화 (승인 → 공유)</span>
      </>}
    </div>
    <div className="stage-subline">{subline}</div>
  </div>
}
