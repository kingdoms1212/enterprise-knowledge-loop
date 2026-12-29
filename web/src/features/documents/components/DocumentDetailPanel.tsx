// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S082] 2026-12-30 문서 성격(AI 제안과 사람 확정)
import { useState } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Chip, LoadingState, Notice } from '../../../common/components/Feedback'
import { formatDateTime } from '../../../common/utils/dateTime'
import { DocumentKnowledgeDraftDialog } from '../../knowledge/components/DocumentKnowledgeDraftDialog'
import type { Session } from '../../session/api/sessionApi'
import { useDocument } from '../model/documents'
import { DocumentActionDialog } from './DocumentActionDialog'
import { DocumentCategoryField } from './DocumentCategoryField'
import type { DocumentAction } from './DocumentActionDialog'
import type { DocumentVersion } from '../api/documentsApi'
import { classificationLabels } from './DocumentList'
import { PolicyRulesDialog } from './PolicyRulesDialog'
import { ParseStatus, PublishStatus } from './DocumentStatus'

const policyLabels: Record<string, [string, 'neutral' | 'primary' | 'warning']> = {
  TEMPLATE: ['템플릿', 'neutral'], INHERITED: ['상위 폴더', 'primary'], OVERRIDE: ['직접', 'warning'],
}

/** Right properties rail of design 10: detail, version history and the permission origin. */
export function DocumentDetailPanel({ session, id, department, onRetired, onClose }: {
  session: Session; id: string; department?: { id: string; name: string }; onRetired: () => void; onClose: () => void
}) {
  const query = useDocument(session, id)
  const [action, setAction] = useState<DocumentAction | null>(null)
  const [draftSource, setDraftSource] = useState<DocumentVersion | null>(null)
  const [policyOpen, setPolicyOpen] = useState(false)
  const [message, setMessage] = useState('')
  if (query.isPending) return <LoadingState label="문서 상세 조회 중" />
  if (query.isError) return <Notice tone="danger" announce action={<Button size="sm" onClick={() => query.refetch()}>다시 조회</Button>}>
    {apiErrorMessage(query.error)}</Notice>

  const { document, policy, versions, actions } = query.data
  const [originLabel, originTone] = policyLabels[policy.origin] ?? ['미지정', 'neutral']
  const current = versions.find((version) => version.versionNumber === document.versionNumber)
  return <>
    <section className="prop-section" aria-labelledby="doc-detail-h">
      <div className="prop-section__head">
        <h2 id="doc-detail-h" className="prop-section__title">문서 상세</h2>
        <Button size="sm" variant="ghost" onClick={onClose}>닫기</Button>
      </div>
      <strong className="board-row__title">{document.title}</strong>
      {query.data.emergencyUntil && <Notice tone="warning">
        긴급 열람 중 · 만료 {formatDateTime(query.data.emergencyUntil)} · 다운로드 불가 · 열람이 기록됩니다
      </Notice>}
      <dl className="prop-dl">
        <dt>보안등급</dt><dd><Chip tone="security">{classificationLabels[policy.classificationLevel] ?? '미지정'}</Chip></dd>
        <dt>게시 상태</dt><dd>{current ? <PublishStatus status={current.publishState} /> : '-'}</dd>
        <dt>파싱·색인</dt><dd><ParseStatus status={document.parseStatus} /></dd>
        <dt>문서 성격</dt><dd><DocumentCategoryField key={(query.data.category?.category ?? '') + (query.data.category?.suggestion?.category ?? '')}
          id={document.id} value={query.data.category ?? null} onSaved={() => { setMessage('문서 성격을 확정했습니다.'); void query.refetch() }} /></dd>
        {department?.id === document.ownerDepartmentId && <><dt>소유 부서</dt><dd>{department.name}</dd></>}
      </dl>
      {(actions?.uploadVersion || actions?.retire) && <div className="row-inline">
        {actions.uploadVersion && <Button size="sm" onClick={() => setAction({ type: 'version', revision: document.rowVersion })}>새 버전 올리기</Button>}
        {actions.retire && <Button size="sm" variant="danger" onClick={() => setAction({ type: 'retire', revision: document.rowVersion })}>문서 폐기</Button>}
      </div>}
      {message && <Notice tone="success" announce>{message}</Notice>}
    </section>
    <section className="prop-section" aria-labelledby="doc-ver-h">
      <h2 id="doc-ver-h" className="prop-section__title">버전 이력</h2>
      {versions.length === 0 ? <p className="card__meta">등록된 버전이 없습니다.</p>
        : <ul className="inspector-list">{versions.map((version) => <li key={version.id} className="inspector-item">
          <div className="row-between">
            <span className="code-id">v{version.versionNumber}{version.versionNumber === document.versionNumber ? ' (현재)' : ''}</span>
            <PublishStatus status={version.publishState} />
          </div>
          <span className="inspector-item__meta">{formatDateTime(version.createdAt)} · <ParseStatus status={version.parseStatus} /></span>
          <div className="version-actions">
            {version.publishState === 'PUBLISHED' && <Button size="sm" onClick={() => setDraftSource(version)}>지식 초안 작성</Button>}
            {actions?.publish && version.publishState === 'PUBLISHED' && <Button size="sm" variant="ghost"
              onClick={() => setAction({ type: 'unpublish', version, revision: document.rowVersion })}>게시 회수</Button>}
            {actions?.publish && version.publishState === 'DRAFT' && (version.parseStatus === 'PARSED'
              ? <Button size="sm" variant="primary" onClick={() => setAction({ type: 'publish', version, revision: document.rowVersion })}>게시</Button>
              : <span className="card__meta">파싱 완료 후 게시 가능</span>)}
          </div>
        </li>)}</ul>}
    </section>
    <section className="prop-section" aria-labelledby="doc-acl-h">
      <div className="prop-section__head">
        <h2 id="doc-acl-h" className="prop-section__title">권한 규칙 (출처 표시)</h2>
        <Button size="sm" onClick={() => setPolicyOpen(true)}>권한 편집</Button>
      </div>
      <div className="inspector-item">
        <div className="row-between"><strong className="inspector-item__title">현재 적용 정책</strong>
          <Chip tone={originTone}>{originLabel}</Chip></div>
        <span className="inspector-item__meta">권한 편집에서 규칙별 출처와 폴더 이동을 확인할 수 있습니다.</span>
      </div>
    </section>
    {policyOpen && <PolicyRulesDialog session={session} kind="documents" id={id}
      onClose={() => setPolicyOpen(false)} onDone={(value) => { setPolicyOpen(false); setMessage(value) }} />}
    {draftSource && <DocumentKnowledgeDraftDialog title={document.title} source={draftSource} onClose={() => setDraftSource(null)} />}
    <DocumentActionDialog session={session} document={document} action={action} onClose={() => setAction(null)}
      onRefresh={() => { setAction(null); void query.refetch() }}
      onDone={(type) => {
        setAction(null)
        if (type === 'retire') { onRetired(); return }
        setMessage(type === 'version' ? '새 버전을 등록했습니다.' : type === 'publish' ? '게시하고 색인 작업을 요청했습니다.' : '게시를 회수했습니다.')
      }} />
  </>
}
