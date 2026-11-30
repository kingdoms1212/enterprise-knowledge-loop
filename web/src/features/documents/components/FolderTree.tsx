// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { ChevronDown, ChevronRight, Settings2 } from 'lucide-react'
import { useState } from 'react'
import { apiErrorMessage, isAuthenticationError } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { LoadingState, Notice } from '../../../common/components/Feedback'
import type { Session } from '../../session/api/sessionApi'
import type { DocumentView, FolderRow } from '../api/documentsApi'
import { useFolders } from '../model/documents'

const documentViews: { id: DocumentView; label: string }[] = [
  { id: 'MY_DEPARTMENT', label: '내 부서 문서함' },
  { id: 'UPLOADED_BY_ME', label: '내가 올린 문서' },
  { id: 'SHARED', label: '공유받은 문서' },
  { id: 'RECENT', label: '최근 문서' },
]

export function viewLabel(view: DocumentView) {
  return documentViews.find(({ id }) => id === view)?.label ?? '문서함'
}

/** Folder pane of design 10. Child folders load on demand and indent by depth. */
export function FolderTree({ session, department, view, folderId, onSelect, onManage }: {
  session: Session; department?: { id: string; name: string }; view: DocumentView
  folderId: string; onSelect: (view: DocumentView, folder?: FolderRow) => void
  onManage: (row: FolderRow) => void
}) {
  return <nav aria-label="문서함 보기"><ul className="folder-tree">
    {documentViews.map(({ id, label }) => <li key={id}>
      <button type="button" className={'folder-btn' + (view === id && !folderId ? ' is-active' : '')}
        aria-current={view === id && !folderId ? 'true' : undefined} onClick={() => onSelect(id)}>{label}</button>
      {id === 'MY_DEPARTMENT' && view === id && department && <FolderBranch
        session={session} department={department.id} parent="" depth={1} selected={folderId}
        onSelect={(folder) => onSelect('MY_DEPARTMENT', folder)} onManage={onManage} />}
    </li>)}
  </ul></nav>
}

type BranchProps = { session: Session; department: string; parent: string; depth: number; selected: string
  onSelect: (row: FolderRow) => void; onManage: (row: FolderRow) => void }

function FolderBranch({ session, department, parent, depth, selected, onSelect, onManage }: BranchProps) {
  const query = useFolders(session, department, parent)
  if (query.isPending) return <LoadingState label="폴더 목록 조회 중" />
  if (query.isError && (!query.data || isAuthenticationError(query.error))) {
    return <Notice tone="danger" announce>{apiErrorMessage(query.error)}</Notice>
  }
  const items = query.data?.pages.flatMap((page) => page.items) ?? []
  if (!items.length) return parent ? <p className="card__meta" style={{ paddingLeft: depth * 12 + 12 }}>하위 폴더 없음</p> : null
  return <ul className="folder-tree">
    {items.map((row) => <FolderNode key={row.folder.id} row={row} session={session} department={department} depth={depth}
      selected={selected} onSelect={onSelect} onManage={onManage} />)}
    {query.hasNextPage && <li><Button size="sm" variant="ghost" onClick={() => query.fetchNextPage()}
      busy={query.isFetchingNextPage}>폴더 더 보기</Button></li>}
    {query.isFetchNextPageError && <li><Notice tone="danger" announce>{apiErrorMessage(query.error)}</Notice></li>}
  </ul>
}

function FolderNode({ row, session, department, depth, selected, onSelect, onManage }: Omit<BranchProps, 'parent'> & { row: FolderRow }) {
  const [expanded, setExpanded] = useState(false)
  const Icon = expanded ? ChevronDown : ChevronRight
  const active = selected === row.folder.id
  return <li>
    <div className="row-inline folder-node" style={{ paddingLeft: depth * 12 }}>
      <button type="button" className="btn btn--ghost btn--sm" aria-expanded={expanded}
        aria-label={row.folder.name + (expanded ? ' 하위 폴더 접기' : ' 하위 폴더 펼치기')}
        onClick={() => setExpanded(!expanded)}><Icon size={14} aria-hidden="true" /></button>
      <button type="button" className={'folder-btn' + (active ? ' is-active' : '')} aria-current={active ? 'true' : undefined}
        onClick={() => onSelect(row)}>{row.folder.name}</button>
      {row.manage && <button type="button" className="btn btn--ghost btn--sm" aria-label={row.folder.name + ' 관리'}
        onClick={() => onManage(row)}><Settings2 size={14} aria-hidden="true" /></button>}
    </div>
    {expanded && <FolderBranch session={session} department={department} parent={row.folder.id} depth={depth + 1}
      selected={selected} onSelect={onSelect} onManage={onManage} />}
  </li>
}
