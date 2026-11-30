// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
import { apiRequest } from '../../../common/api/client'

type DraftInput = {
  title: string
  kind: 'REFERENCE' | 'SOLUTION' | 'LESSON'
  body: string
  source_refs: { source_role: 'PRIMARY'; document_version_id: string; source_locator: string }[]
}

export type SavedDraft = { knowledge_id: string; version_id: string; row_version: number }

export const knowledgeDraftApi = {
  create(input: DraftInput, idempotencyKey: string) {
    return apiRequest<SavedDraft>('/knowledge', { method: 'POST', body: input, idempotencyKey })
  },
  edit(draft: SavedDraft, body: string) {
    const path = '/knowledge/' + encodeURIComponent(draft.knowledge_id) + '/versions/' + encodeURIComponent(draft.version_id)
    return apiRequest<Pick<SavedDraft, 'version_id' | 'row_version'>>(path, {
      method: 'PATCH', body: { body, expected_version: draft.row_version },
    })
  },
}
