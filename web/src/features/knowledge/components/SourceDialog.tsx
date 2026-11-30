// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { LoadingState, Notice } from '../../../common/components/Feedback'
import { documentsApi } from '../../documents/api/documentsApi'
import { knowledgeWorkspaceApi } from '../api/knowledgeWorkspaceApi'
import type { KnowledgeDraftDetail } from '../api/knowledgeWorkspaceApi'

/**
 * Adds a published document the drafter can read as a RELATED official source (design 6.3.1). Only the published
 * version of a document can be a source; the drafter names the exact location (page, section).
 */
export function SourceDialog({ detail, onClose, onDone }: { detail: KnowledgeDraftDetail; onClose: () => void; onDone: () => void }) {
  const documents = useQuery({ queryKey: ['source-documents'], queryFn: async ({ signal }) => {
    const pages = await Promise.all((['MY_DEPARTMENT', 'SHARED'] as const).map((view) => documentsApi.list(view, '', null, signal)))
    const seen = new Set<string>()
    return pages.flatMap((page) => page.items).filter(({ document }) => !seen.has(document.id) && seen.add(document.id))
  } })
  const [document, setDocument] = useState('')
  const [locator, setLocator] = useState('')
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const existing = new Set(detail.sources.map((source) => source.documentId))

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!document) { setError('근거로 쓸 문서를 골라 주세요.'); return }
    if (!locator.trim()) { setError('근거 위치(쪽·절)를 입력해 주세요.'); return }
    setPending(true); setError('')
    try {
      const selected = await documentsApi.get(document)
      const published = selected.versions.find((version) => version.publishState === 'PUBLISHED')
      if (!published) { setError('게시된 버전이 있는 문서만 근거로 쓸 수 있습니다.'); return }
      await knowledgeWorkspaceApi.addSource(detail, published.id, locator.trim())
      onDone()
    } catch (failure) {
      setError(apiErrorMessage(failure, '이미 근거로 연결됐거나 보안 등급이 지식보다 높은 문서입니다.'))
    } finally { setPending(false) }
  }

  return <Dialog open title="공식 근거 추가" onClose={() => { if (!pending) onClose() }}>
    <form className="form-stack" onSubmit={(event) => void submit(event)} noValidate>
      {documents.isPending ? <LoadingState label="문서 목록 조회 중" />
        : documents.isError ? <Notice tone="danger">{apiErrorMessage(documents.error)}</Notice>
        : <div className="field-group">
          <label htmlFor="source-document" className="field-label">문서<span className="field-req" aria-hidden="true">*</span></label>
          <select id="source-document" className="select-input" value={document} onChange={(event) => setDocument(event.target.value)}>
            <option value="">선택</option>
            {documents.data.filter(({ document: row }) => !existing.has(row.id)).map(({ document: row }) =>
              <option key={row.id} value={row.id}>{row.title}{row.versionNumber ? ' (v' + row.versionNumber + ')' : ''}</option>)}
          </select>
        </div>}
      <div className="field-group">
        <label htmlFor="source-locator" className="field-label">근거 위치<span className="field-req" aria-hidden="true">*</span></label>
        <input id="source-locator" className="text-input" value={locator} maxLength={2000} placeholder="예: 4쪽, 3.2절"
          onChange={(event) => setLocator(event.target.value)} />
      </div>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions">
        <Button onClick={onClose} disabled={pending}>취소</Button>
        <Button type="submit" variant="primary" busy={pending}>추가</Button>
      </div>
    </form>
  </Dialog>
}
