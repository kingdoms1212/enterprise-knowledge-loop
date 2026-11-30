// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
// [S030] 2026-11-29 실제 Core 연동 점검에서 찾은 화면 문제 수정
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Chip, EmptyState, LoadingState, Notice } from '../../common/components/Feedback'
import { formatDateTime } from '../../common/utils/dateTime'
import { departmentInboxApi, type DepartmentInboxItem } from '../../features/knowledge/api/departmentInboxApi'
import { KnowledgeBody } from '../../features/knowledge/components/KnowledgeBody'
import { FeedbackStrip } from '../../features/feedback/components/FeedbackStrip'
import { knowledgeWorkspaceApi } from '../../features/knowledge/api/knowledgeWorkspaceApi'
import type { Session } from '../../features/session/api/sessionApi'
import { useAssignments, useSession, workspaceKey } from '../../features/session/model/session'

export function DepartmentInboxPage() {
  const { data: session } = useSession()
  return session ? <Inbox session={session} /> : null
}

/** S09 부서 지식함 (design 09): delivered knowledge on the left, preview and explicit read confirmation on the right. */
function Inbox({ session }: { session: Session }) {
  const [params, setParams] = useSearchParams()
  const [tab, setTab] = useState<'unread' | 'read'>('unread')
  const assignments = useAssignments(session)
  const department = assignments.data?.find(({ id }) => id === session.assignmentId)?.departmentName
  const query = useInfiniteQuery({ queryKey: [...workspaceKey(session), 'department-inbox'],
    queryFn: ({ pageParam, signal }) => departmentInboxApi.list(pageParam, signal), initialPageParam: null as string | null,
    getNextPageParam: (page) => page.nextCursor,
  })
  const items = query.data?.pages.flatMap((page) => page.items) ?? []
  const requested = params.get('item') ?? params.get('delivery')
  const version = params.get('version')
  const selected = items.find((item) => item.id === requested || (version && item.versionId === version))
  const unread = items.filter((item) => !item.acknowledgedAt)
  const read = items.filter((item) => item.acknowledgedAt)
  const visible = tab === 'unread' ? unread : read

  return <main className="master-detail">
    <section className="master-pane" aria-label="배포된 지식 목록">
      <div className="master-pane__head">
        <div className="row-between">
          <h1 className="card__title">부서 지식함</h1>
          <span className="card__meta">{department ?? '현재 소속'} 수신</span>
        </div>
        <div className="seg-filters" role="group" aria-label="열람 확인 상태">
          <button type="button" className={'seg-btn' + (tab === 'unread' ? ' is-active' : '')} aria-pressed={tab === 'unread'}
            onClick={() => setTab('unread')}>미확인 ({unread.length})</button>
          <button type="button" className={'seg-btn' + (tab === 'read' ? ' is-active' : '')} aria-pressed={tab === 'read'}
            onClick={() => setTab('read')}>확인 완료 ({read.length})</button>
        </div>
      </div>
      {query.isPending ? <div className="master-pane__head"><LoadingState label="전달된 지식 조회 중" /></div>
        : query.isError ? <div className="master-pane__head"><Notice tone="danger" announce action={
          <Button size="sm" onClick={() => void query.refetch()}>다시 조회</Button>}>{apiErrorMessage(query.error)}</Notice></div>
        : !visible.length ? <EmptyState title={tab === 'unread' ? '확인할 지식이 없습니다.' : '확인한 지식이 없습니다.'}
          description="승인된 지식이 부서로 배포되면 표시됩니다." />
        : <ul className="master-list">{visible.map((item) => <li key={item.id}>
          <button type="button" className={'master-row' + (selected?.id === item.id ? ' is-selected' : '')}
            aria-current={selected?.id === item.id ? 'true' : undefined} onClick={() => setParams({ item: item.id })}>
            <span className="row-between">
              {item.acknowledgedAt ? <Chip tone="success">열람 확인됨</Chip> : <Chip tone="warning">열람 확인 필요</Chip>}
              <span className="card__meta">{formatDateTime(item.deliveredAt)}</span>
            </span>
            <strong className="board-row__title">{item.title}</strong>
            <span className="card__meta">v{item.versionNumber}{item.acknowledgedAt ? ' · 확인 ' + formatDateTime(item.acknowledgedAt) : ' · 검색 가능'}</span>
          </button>
        </li>)}</ul>}
      {query.hasNextPage && <div className="master-pane__head"><Button size="sm" busy={query.isFetchingNextPage}
        onClick={() => void query.fetchNextPage()}>더 보기</Button></div>}
    </section>
    <section className="detail-pane" aria-label="지식 미리보기">
      {selected ? <KnowledgeReceipt key={selected.id} session={session} item={selected} />
        : <EmptyState title="지식을 선택해 주세요." description="왼쪽 목록에서 전달된 지식을 고르면 본문과 열람 확인이 열립니다." />}
    </section>
  </main>
}

function KnowledgeReceipt({ session, item }: { session: Session; item: DepartmentInboxItem }) {
  const client = useQueryClient()
  const scope = workspaceKey(session)
  const detail = useQuery({
    queryKey: [...scope, 'knowledge-detail', item.versionId],
    queryFn: ({ signal }) => knowledgeWorkspaceApi.detail(item.versionId, signal),
  })
  const acknowledge = useMutation({ mutationFn: () => departmentInboxApi.acknowledge(item.id),
    onSuccess: () => client.invalidateQueries({ queryKey: [...scope, 'department-inbox'] }),
  })
  if (detail.isPending) return <LoadingState label="지식 본문 조회 중" />
  if (detail.isError) return <Notice tone="danger" announce>{apiErrorMessage(detail.error)}</Notice>
  const issue = detail.data.sources.find((source) => source.issueId)
  const documents = detail.data.sources.filter((source) => source.documentId)

  return <>
    <div className="row-between">
      <div className="issue-head-compact">
        <div className="issue-breadcrumb">
          <Chip tone="success">게시</Chip>
          <Chip tone="primary">검색 가능</Chip>
        </div>
        <h2 className="page-h1">{detail.data.version.title} v{detail.data.version.versionNumber}</h2>
      </div>
      <span className="row-inline"><span className="confirmed-stamp">배포 {formatDateTime(item.deliveredAt)}</span>
        <Link to={'/knowledge?version=' + encodeURIComponent(item.versionId)} className="btn btn--link">지식 상세</Link></span>
    </div>
    <section className="card" aria-label="배포된 지식 본문 미리보기">
      <div className="card__head">
        <span className="card__title">본문 미리보기</span>
        {issue && <span className="card__meta">원본 이슈: <Link to={'/issues/' + issue.issueId}>{issue.title}</Link></span>}
      </div>
      <div className="card__body stack">
        <KnowledgeBody text={detail.data.body} />
        {documents.map((source) => <div key={source.documentId} className="inspector-item">
          <span className="field-label">공식 근거</span>
          <Link to={'/documents?document=' + encodeURIComponent(source.documentId ?? '')} className="inspector-item__title">
            {source.title}{source.versionNumber ? ' v' + source.versionNumber : ''}{source.locator ? ' · ' + source.locator : ''}</Link>
        </div>)}
        <FeedbackStrip key={item.versionId} target="KNOWLEDGE" subject={{ knowledge_version_id: item.versionId }}
          question="이 지식에 보완할 점이 있나요? 소유 부서에 전달됩니다." />
      </div>
    </section>
    <section className="decision-card" aria-label="열람 확인">
      <div className="row-between">
        <span className="card__meta">{item.acknowledgedAt ? formatDateTime(item.acknowledgedAt) + '에 열람 확인했습니다.'
          : '단순히 열어 본 것과 달리, [열람 확인]을 눌러야 부서 지식 배포 확인 기록에 반영됩니다.'}</span>
        {item.acknowledgedAt ? <Chip tone="success">열람 확인 완료</Chip>
          : <Button variant="primary" busy={acknowledge.isPending} onClick={() => acknowledge.mutate()}>열람 확인</Button>}
      </div>
      {acknowledge.isError && <Notice tone="danger" announce>{apiErrorMessage(acknowledge.error)}</Notice>}
    </section>
  </>
}
