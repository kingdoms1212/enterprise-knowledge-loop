// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { apiErrorMessage } from '../../common/api/client'
import { buttonClass, Button } from '../../common/components/Button'
import { Chip, EmptyState, LoadingState, Notice } from '../../common/components/Feedback'
import { formatDateTime } from '../../common/utils/dateTime'
import { MiniStage } from '../../features/issue/components/IssueParts'
import { issueCode, issueGroup, useIssueQueue } from '../../features/issue/model/issue'
import type { IssueGroup } from '../../features/issue/model/issue'
import type { IssueRow } from '../../features/issue/api/issueApi'
import { useReceivedTasks } from '../../features/issue/model/collaboration'
import { knowledgeWorkspaceApi } from '../../features/knowledge/api/knowledgeWorkspaceApi'
import { KnowledgeFollowUps } from '../../features/knowledge/components/KnowledgeFollowUps'
import { useSession, workspaceKey } from '../../features/session/model/session'
import type { Session } from '../../features/session/api/sessionApi'

const filters: [IssueGroup | 'all', string][] = [['all', '전체'], ['triage', '분류 전'], ['active', '처리 중'], ['closed', '종결']]
const taskStatus: Record<string, [string, 'warning' | 'primary' | 'success' | 'danger' | 'neutral']> = {
  REQUESTED: ['요청', 'warning'], ACCEPTED: ['수락', 'primary'], IN_PROGRESS: ['처리 중', 'primary'],
  COMPLETED: ['완료', 'success'], RETURNED: ['반송', 'danger'], CANCELLED: ['취소', 'neutral'],
}

export function MyWorkPage() {
  const { data: session } = useSession()
  return session ? <WorkOverview session={session} /> : null
}

function nextAction(row: IssueRow) {
  switch (issueGroup(row.state)) {
    case 'triage': return row.state === 'QUARANTINED' ? '정제 검토 필요' : row.state === 'ANALYZED' ? 'AI 분류 제안 확정'
      : row.state === 'ANALYSIS_FAILED' ? '직접 분류' : '정제·분석 대기'
    case 'active': return '처리 결과 기록 후 종결'
    default: return '종결 완료'
  }
}

/** S01 내 업무 (design 02-work): AI band, full-width issue ledger and the three-column workboard. */
function WorkOverview({ session }: { session: Session }) {
  const navigate = useNavigate()
  const [filter, setFilter] = useState<IssueGroup | 'all'>('all')
  const issues = useIssueQueue(session)
  const received = useReceivedTasks(session)
  const reviews = useQuery({ queryKey: [...workspaceKey(session), 'knowledge', 'reviews', 'work'],
    queryFn: ({ signal }) => knowledgeWorkspaceApi.list('reviews', null, signal) })
  const rows = issues.data?.pages.flatMap((page) => page.items) ?? []
  const visible = rows.filter((row) => filter === 'all' || issueGroup(row.state) === filter)
  const suggestions = rows.filter((row) => row.state === 'ANALYZED').slice(0, 3)

  function ask(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const question = String(new FormData(event.currentTarget).get('question') ?? '').trim()
    navigate(question ? '/query?q=' + encodeURIComponent(question) : '/query')
  }

  return <main className="studio-canvas">
    <section className="ai-band" aria-labelledby="work-h1">
      <form className="ai-band__row" onSubmit={ask}>
        <h1 id="work-h1" className="page-h1">내 업무</h1>
        <div>
          <label htmlFor="work-ai-input" className="sr-only">내부 AI 질의 입력</label>
          <input id="work-ai-input" name="question" type="text" className="text-input"
            placeholder="읽기 권한이 있는 문서와 검증된 지식에서만 답합니다" />
        </div>
        <button type="submit" className="btn btn--ai">내부 AI 질문</button>
      </form>
      {suggestions.length > 0 && <div className="ai-queue-row" aria-label="AI 제안 대기 목록">
        <span className="card__meta">AI 제안 대기</span>
        {suggestions.map((row) => <Link key={row.id} to={'/issues/' + row.id} className="ai-pill-link">
          <Chip tone="ai">AI 제안</Chip>
          <span className="code-id">{issueCode(row.issueNo)}</span>
          <span>분류 확정 대기</span>
        </Link>)}
      </div>}
    </section>
    <section className="card" aria-labelledby="ledger-title">
      <div className="card__head">
        <h2 id="ledger-title" className="card__title">내 VOC 이슈</h2>
        <div className="seg-filters" role="group" aria-label="이슈 상태 필터">
          {filters.map(([id, label]) => <button key={id} type="button" aria-pressed={filter === id}
            className={'seg-btn' + (filter === id ? ' is-active' : '')} onClick={() => setFilter(id)}>{label}</button>)}
        </div>
      </div>
      {issues.isPending ? <div className="card__body"><LoadingState label="내 업무 불러오는 중" /></div>
        : issues.isError ? <div className="card__body"><Notice tone="danger" announce action={
          <Button size="sm" onClick={() => void issues.refetch()}>다시 조회</Button>}>{apiErrorMessage(issues.error)}</Notice></div>
        : !visible.length ? <EmptyState title="표시할 이슈가 없습니다." description="다른 상태를 선택하거나 VOC 이슈 화면에서 새로 접수해 주세요." />
        : <div className="table-scroll"><table className="ledger-table">
          <caption className="sr-only">내 VOC 이슈</caption>
          <thead><tr>
            <th scope="col">이슈 번호</th><th scope="col">제목</th><th scope="col">진행 단계</th>
            <th scope="col">다음 할 일</th><th scope="col">시각</th><th scope="col"><span className="sr-only">동작</span></th>
          </tr></thead>
          <tbody>{visible.map((row) => <tr key={row.id}>
            <td><span className="code-id">{issueCode(row.issueNo)}</span></td>
            <td><strong>{row.title ?? '정제 중인 이슈'}</strong>
              {row.synthetic && <div className="board-row__meta"><Chip tone="demo">포트폴리오 시연용 가상 VOC</Chip></div>}</td>
            <td><MiniStage issue={row} /></td>
            <td>{nextAction(row)}</td>
            <td>{formatDateTime(row.receivedAt)}</td>
            <td><Link to={'/issues/' + row.id} aria-label={issueCode(row.issueNo) + ' 이슈 열기'}
              className={buttonClass(issueGroup(row.state) === 'active' ? 'primary' : issueGroup(row.state) === 'closed' ? 'ghost' : 'secondary', 'sm')}>
              {issueGroup(row.state) === 'active' ? '이슈 열기' : issueGroup(row.state) === 'closed' ? '보기' : '검토'}</Link></td>
          </tr>)}</tbody>
        </table></div>}
      {issues.hasNextPage && <div className="card__body"><Button size="sm" busy={issues.isFetchingNextPage}
        onClick={() => void issues.fetchNextPage()}>이슈 더 보기</Button></div>}
    </section>
    <div className="lower-board">
      <section className="card" aria-labelledby="b-collab">
        <div className="card__head"><h2 id="b-collab" className="card__title">받은 협업 요청</h2></div>
        {received.data?.length ? <ul className="board-list">{received.data.slice(0, 5).map((task) => {
          const [label, tone] = taskStatus[task.status] ?? [task.status, 'neutral']
          return <li key={task.id} className="board-row">
            <div className="board-row__top"><Chip tone={tone}>{label}</Chip>{task.required && <Chip tone="neutral">필수</Chip>}</div>
            <Link to={'/issues/' + task.issueId + '?task=' + task.id} className="board-row__title">{task.note}</Link>
            <span className="board-row__meta">{task.department}{task.dueAt ? ' · 기한 ' + formatDateTime(task.dueAt) : ''}</span>
          </li>
        })}</ul> : <EmptyState title="받은 협업 요청이 없습니다." description="다른 부서가 협업을 요청하면 표시됩니다." />}
      </section>
      <section className="card" aria-labelledby="b-approval">
        <div className="card__head"><h2 id="b-approval" className="card__title">승인 대기 지식</h2></div>
        {reviews.data?.items.length ? <ul className="board-list">{reviews.data.items.slice(0, 5).map((row) => <li key={row.id} className="board-row">
          <div className="board-row__top"><Chip tone="ai">AI 초안 기반</Chip><Chip tone="warning">승인 대기</Chip></div>
          <Link to={'/knowledge?view=reviews&version=' + row.id} className="board-row__title">{row.title} v{row.versionNumber}</Link>
        </li>)}</ul> : <EmptyState title="승인할 지식이 없습니다." description="내 차례인 승인이 생기면 표시됩니다." />}
      </section>
      <KnowledgeFollowUps session={session} />
    </div>
  </main>
}
