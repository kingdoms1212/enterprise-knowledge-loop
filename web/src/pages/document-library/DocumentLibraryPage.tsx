// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { FilePlus2, FolderPlus } from 'lucide-react'
import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { Button } from '../../common/components/Button'
import { Notice } from '../../common/components/Feedback'
import { uuidPattern } from '../../common/utils/uuid'
import { DocumentDetailPanel } from '../../features/documents/components/DocumentDetailPanel'
import { DocumentList } from '../../features/documents/components/DocumentList'
import { FolderTree, viewLabel } from '../../features/documents/components/FolderTree'
import { FolderDialog } from '../../features/documents/components/FolderDialog'
import { UploadDialog } from '../../features/documents/components/UploadDialog'
import type { DocumentView, FolderRow } from '../../features/documents/api/documentsApi'
import { useLibraryCapabilities } from '../../features/documents/model/documents'
import type { Session } from '../../features/session/api/sessionApi'
import { useAssignments, useSession } from '../../features/session/model/session'

export function DocumentLibraryPage() {
  const { data: session } = useSession()
  return session ? <DocumentLibrary session={session} /> : null
}

/** S10 문서함 (design 10): folder pane, document ledger and the docked document rail. */
function DocumentLibrary({ session }: { session: Session }) {
  const [params, setParams] = useSearchParams()
  const assignments = useAssignments(session)
  const capabilities = useLibraryCapabilities(session)
  const selectedAssignment = assignments.data?.find((item) => item.id === session.assignmentId)
  const department = selectedAssignment && { id: selectedAssignment.departmentId, name: selectedAssignment.departmentName }
  const documentId = params.get('document') ?? ''
  const hasSelection = uuidPattern.test(documentId)
  const rawFolder = params.get('folder') ?? ''
  const view = parseView(params.get('view'))
  const folder = view === 'MY_DEPARTMENT' && uuidPattern.test(rawFolder) ? rawFolder : ''
  const [folderName, setFolderName] = useState('')
  const [uploadOpen, setUploadOpen] = useState(false)
  const [uploaded, setUploaded] = useState('')
  const [retired, setRetired] = useState(false)
  const [folderDialog, setFolderDialog] = useState<{ target: FolderRow | null } | null>(null)
  const [folderMessage, setFolderMessage] = useState('')
  const title = folder && folderName ? folderName : view === 'MY_DEPARTMENT' && department ? department.name + ' 문서함' : viewLabel(view)

  function selectDocument(id: string) {
    setRetired(false)
    setParams((current) => {
      const next = new URLSearchParams(current)
      next.set('document', id)
      return next
    })
  }

  function selectFolder(nextView: DocumentView, selected?: FolderRow) {
    setRetired(false)
    setFolderName(selected?.folder.name ?? '')
    const next = new URLSearchParams({ view: nextView })
    if (selected) next.set('folder', selected.folder.id)
    setParams(next)
  }

  function closeDocument() {
    setParams((current) => {
      const next = new URLSearchParams(current)
      next.delete('document')
      return next
    })
  }

  return <main className="docs-layout" data-detail-open={hasSelection || undefined}>
    <aside className="folder-pane" aria-label="문서 폴더 트리">
      <div className="row-between">
        <h2 className="prop-section__title">폴더</h2>
        {department && capabilities.data?.manageFolders && <Button size="sm" variant="ghost" aria-label="새 폴더"
          onClick={() => setFolderDialog({ target: null })}><FolderPlus size={14} aria-hidden="true" /></Button>}
      </div>
      <FolderTree session={session} department={department} view={view} folderId={folder} onSelect={selectFolder}
        onManage={(target) => setFolderDialog({ target })} />
    </aside>
    <section className="studio-canvas docs-canvas" aria-labelledby="docs-h1">
      <div className="row-between">
        <div>
          <div className="page-crumb">문서함 / {title}</div>
          <h1 id="docs-h1" className="page-h1">{title}</h1>
        </div>
        <div className="row-inline">
          <span className="card__meta">게시된 문서만 AI 질의 근거로 사용됩니다.</span>
          {department && capabilities.data?.upload && <Button variant="primary" onClick={() => setUploadOpen(true)}>
            <FilePlus2 size={16} aria-hidden="true" />업로드</Button>}
        </div>
      </div>
      {uploaded === documentId && uploaded && <Notice tone="success" announce>문서를 등록했습니다. 파싱이 끝나면 게시할 수 있습니다.</Notice>}
      {retired && <Notice tone="success" announce>문서를 폐기했습니다.</Notice>}
      {folderMessage && <Notice tone="success" announce>{folderMessage}</Notice>}
      <div className="card">
        <DocumentList session={session} view={view} folder={folder} selected={documentId} onSelect={selectDocument} />
      </div>
    </section>
    <aside className="properties-rail" aria-label="선택 문서 상세 및 권한 설정">
      {hasSelection ? <DocumentDetailPanel key={documentId} session={session} id={documentId} department={department}
        onClose={closeDocument} onRetired={() => { setRetired(true); closeDocument() }} />
        : <p className="card__meta">문서를 고르면 상세, 버전 이력과 권한 출처가 표시됩니다.</p>}
    </aside>
    {department && capabilities.data?.upload && <UploadDialog session={session} department={department} folder={folder}
      open={uploadOpen} onClose={() => setUploadOpen(false)}
      onUploaded={(id) => { selectDocument(id); setUploaded(id); setUploadOpen(false) }} />}
    {department && folderDialog && <FolderDialog session={session} department={department.id} target={folderDialog.target}
      onClose={() => setFolderDialog(null)} onDone={(command) => {
        if (command.type === 'archive' && command.target.folder.id === folder) selectFolder('MY_DEPARTMENT')
        setFolderMessage(command.type === 'archive' ? '폴더를 보관했습니다.'
          : command.type === 'rename' ? '폴더 이름을 변경했습니다.' : '폴더를 생성했습니다.')
        setFolderDialog(null)
      }} />}
  </main>
}

function parseView(value: string | null): DocumentView {
  switch (value) {
    case 'UPLOADED_BY_ME':
    case 'SHARED':
    case 'RECENT':
      return value
    default:
      return 'MY_DEPARTMENT'
  }
}
