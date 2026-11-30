// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S030] 2026-11-29 실제 Core 연동 점검에서 찾은 화면 문제 수정
import { useQuery } from '@tanstack/react-query'
import type { FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Chip, EmptyState, LoadingState } from '../../common/components/Feedback'
import { formatDateTime } from '../../common/utils/dateTime'
import { MiniStage } from '../../features/issue/components/IssueParts'
import { issueCode, issueGroup, useIssueQueue } from '../../features/issue/model/issue'
import { departmentInboxApi } from '../../features/knowledge/api/departmentInboxApi'
import { knowledgeWorkspaceApi } from '../../features/knowledge/api/knowledgeWorkspaceApi'
import { useAssignments, useSession, workspaceKey } from '../../features/session/model/session'
import type { Session } from '../../features/session/api/sessionApi'

const kindLabels: Record<string, string> = { REFERENCE: '참고 자료', SOLUTION: '해결 방법', LESSON: '교훈' }

export function MainPage() {
  const { data: session } = useSession()
  return session ? <Overview session={session} /> : null
}

/** 업무 현황 (design 00-main): visible queues only; counts are what this user can already read. */
function Overview({ session }: { session: Session }) {
  const navigate = useNavigate()
  const issues = useIssueQueue(session)
  const assignments = useAssignments(session)
  const department = assignments.data?.find(({ id }) => id === session.assignmentId)?.departmentName
  const reviews = useQuery({ queryKey: [...workspaceKey(session), 'knowledge', 'reviews', 'home'],
    queryFn: ({ signal }) => knowledgeWorkspaceApi.list('reviews', null, signal) })
  const drafts = useQuery({ queryKey: [...workspaceKey(session), 'knowledge', 'drafts', 'home'],
    queryFn: ({ signal }) => knowledgeWorkspaceApi.list('drafts', null, signal) })
  const inbox = useQuery({ queryKey: [...workspaceKey(session), 'department-inbox', 'home'],
    queryFn: ({ signal }) => departmentInboxApi.list(null, signal) })
  const rows = issues.data?.pages.flatMap((page) => page.items) ?? []
  const open = rows.filter((row) => issueGroup(row.state) !== 'closed')
  const approvals = [...(reviews.data?.items ?? []), ...(drafts.data?.items ?? [])]

  function ask(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const question = String(new FormData(event.currentTarget).get('question') ?? '').trim()
    navigate(question ? '/query?q=' + encodeURIComponent(question) : '/query')
  }

  return <main className="studio-canvas">
    <div className="row-between">
      <div>
        <div className="page-crumb">{department ?? '업무 소속'} / 업무</div>
        <h1 className="page-h1">업무 현황</h1>
      </div>
    </div>
    <section className="summary-cards-3" aria-label="내 담당 업무 단계별 대기 건수">
      <Summary to="/issues" label="처리 예정 VOC 이슈" count={issues.isPending ? null : open.length} foot="접수·분류 및 처리 진행 이슈" />
      <Summary to="/knowledge" label="지식 승인 대기" count={reviews.isPending ? null : reviews.data?.items.length ?? 0}
        foot="관련 부서 합의 · 승인자 승인 진행 중" />
      <Summary to="/department-inbox" label="지식화 완료" count={inbox.isPending ? null : inbox.data?.items.length ?? 0}
        foot="공식 지식으로 게시 · 부서 지식함 배포" />
    </section>
    <section className="ai-band" aria-label="게시 문서·지식 내부 AI 질문">
      <form className="ai-band__row--simple" onSubmit={ask}>
        <div>
          <label htmlFor="home-ai-query" className="sr-only">게시 문서·게시 지식 질문</label>
          <input id="home-ai-query" name="question" type="text" className="text-input"
            placeholder="현재 권한으로 읽을 수 있는 문서·지식에 질문하기 (예: 문서 검색이 느릴 때 무엇부터 확인하나요?)" />
        </div>
        <button type="submit" className="btn btn--primary">내부 AI 질문</button>
      </form>
    </section>
    <section className="card" aria-labelledby="home-issues">
      <div className="card__head">
        <h2 id="home-issues" className="card__title">처리 예정 VOC 이슈</h2>
        <Link to="/work" className="btn btn--link">내 업무 전체 보기</Link>
      </div>
      {issues.isPending ? <div className="card__body"><LoadingState label="이슈 불러오는 중" /></div>
        : !open.length ? <EmptyState title="처리할 VOC 이슈가 없습니다." description="새 VOC가 접수되면 이곳에 나타납니다." />
        : <div className="table-scroll"><table className="ledger-table">
          <caption className="sr-only">처리 예정 VOC 이슈</caption>
          <thead><tr><th scope="col">이슈 번호 · 문의</th><th scope="col">접수 시각</th><th scope="col">진행 단계</th></tr></thead>
          <tbody>{open.slice(0, 6).map((row) => <tr key={row.id}>
            <td><Link to={'/issues/' + row.id} className="row-inline">
              <span className="code-id">{issueCode(row.issueNo)}</span>
              {row.synthetic && <Chip tone="demo">포트폴리오 시연용 가상 VOC</Chip>}
              <strong>{row.title ?? '정제 중인 이슈'}</strong>
            </Link></td>
            <td>{formatDateTime(row.receivedAt)}</td>
            <td><MiniStage issue={row} /></td>
          </tr>)}</tbody>
        </table></div>}
    </section>
    <div className="home-bottom-2">
      <section className="card" aria-labelledby="home-approvals">
        <div className="card__head">
          <h2 id="home-approvals" className="card__title">진행 중인 지식 승인</h2>
          <Link to="/knowledge" className="btn btn--link">전체 보기</Link>
        </div>
        {approvals.length ? <ul className="flat-list">{approvals.slice(0, 4).map((row) => <li key={row.id} className="flat-list__item">
          <div className="flat-list__main">
            <Link to={'/knowledge?version=' + row.id} className="flat-list__title">{row.title} v{row.versionNumber}</Link>
            <span className="flat-list__meta">{kindLabels[row.kind] ?? row.kind}</span>
          </div>
          <Chip tone={row.state === 'REVIEW' ? 'warning' : 'ai'}>{row.state === 'REVIEW' ? '승인 대기' : '초안'}</Chip>
        </li>)}</ul> : <EmptyState title="진행 중인 지식 승인이 없습니다." description="지식으로 남긴 이슈가 올라오면 표시됩니다." />}
      </section>
      <section className="card" aria-labelledby="home-published">
        <div className="card__head">
          <h2 id="home-published" className="card__title">게시된 지식</h2>
          <Link to="/department-inbox" className="btn btn--link">전체 보기</Link>
        </div>
        {inbox.data?.items.length ? <ul className="flat-list">{inbox.data.items.slice(0, 4).map((row) => <li key={row.id} className="flat-list__item">
          <div className="flat-list__main">
            <Link to={'/department-inbox?item=' + row.id} className="flat-list__title">{row.title}</Link>
            <span className="flat-list__meta">v{row.versionNumber} · {formatDateTime(row.deliveredAt)} 전달</span>
          </div>
          <Chip tone="success">게시</Chip>
        </li>)}</ul> : <EmptyState title="부서에 전달된 지식이 없습니다." description="승인된 지식이 배포되면 표시됩니다." />}
      </section>
    </div>
  </main>
}

function Summary({ to, label, count, foot }: { to: string; label: string; count: number | null; foot: string }) {
  return <Link to={to} className="summary-card">
    <span className="summary-card__label">{label}</span>
    <div className="summary-card__metric">
      <span className="summary-card__num">{count ?? '–'}</span>
      <span className="summary-card__unit">건</span>
    </div>
    <div className="summary-card__foot"><span>{foot}</span><span aria-hidden="true">›</span></div>
  </Link>
}
