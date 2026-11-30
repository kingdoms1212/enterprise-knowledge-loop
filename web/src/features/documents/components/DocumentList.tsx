// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Chip, EmptyState, LoadingState, Notice } from '../../../common/components/Feedback'
import { Table } from '../../../common/components/Table'
import { formatDateTime } from '../../../common/utils/dateTime'
import type { Session } from '../../session/api/sessionApi'
import type { DocumentView } from '../api/documentsApi'
import { useDocumentList } from '../model/documents'
import { ParseStatus } from './DocumentStatus'

export const classificationLabels = ['공개', '사내', '대외비', '제한']

/** Ledger of design 10: title, version, security level, processing status and the permission origin. */
export function DocumentList({ session, view, folder, selected, onSelect }: {
  session: Session; view: DocumentView; folder: string; selected: string; onSelect: (id: string) => void
}) {
  const query = useDocumentList(session, view, folder)
  if (query.isPending) return <div className="card__body"><LoadingState label="문서 목록 조회 중" /></div>
  if (query.isError && !query.isFetchNextPageError) return <div className="card__body">
    <Notice tone="danger" announce action={<Button size="sm" onClick={() => query.refetch()}>다시 조회</Button>}>
      {apiErrorMessage(query.error)}</Notice>
  </div>
  const rows = query.data?.pages.flatMap((page) => page.items) ?? []
  if (!rows.length) return <EmptyState title="표시할 문서가 없습니다." description="다른 보기나 폴더를 선택해 주세요." />

  return <>
    <Table label="문서 목록" rows={rows} rowKey={({ document }) => document.id} selected={({ document }) => document.id === selected}
      columns={[
        { key: 'title', heading: '문서 제목', cell: ({ document, updatedAt }) => <>
          <button type="button" className="btn btn--link doc-title-btn" aria-current={selected === document.id ? 'true' : undefined}
            onClick={() => onSelect(document.id)}><strong>{document.title}</strong></button>
          <div className="board-row__meta">{formatDateTime(updatedAt)} 수정</div>
        </> },
        { key: 'version', heading: '버전', cell: ({ document }) =>
          <span className="code-id">{document.versionNumber ? 'v' + document.versionNumber : '–'}</span> },
        { key: 'level', heading: '보안등급', cell: ({ classificationLevel }) =>
          <Chip tone="security">{classificationLabels[classificationLevel] ?? '미지정'}</Chip> },
        { key: 'status', heading: '파싱·색인', cell: ({ document }) => <ParseStatus status={document.parseStatus} /> },
        { key: 'policy', heading: '권한 예외', cell: ({ policyOrigin }) => policyOrigin === 'OVERRIDE'
          ? <Chip tone="warning">직접 예외</Chip> : <span className="card__meta">상속</span> },
      ]} />
    {query.isFetchNextPageError && <div className="card__body"><Notice tone="danger" announce>{apiErrorMessage(query.error)}</Notice></div>}
    {query.hasNextPage && <div className="card__body"><Button size="sm" onClick={() => query.fetchNextPage()}
      busy={query.isFetchingNextPage}>문서 더 보기</Button></div>}
  </>
}
