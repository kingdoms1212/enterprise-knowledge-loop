// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
import { apiRequest } from '../../../common/api/client'
import { cursorPath, type CursorPage } from '../../../common/api/cursorPage'

export type DepartmentInboxItem = {
  id: string; versionId: string; title: string; versionNumber: number; deliveredAt: string; acknowledgedAt: string | null
}

export const departmentInboxApi = {
  list: (cursor: string | null, signal?: AbortSignal) =>
    apiRequest<CursorPage<DepartmentInboxItem>>(cursorPath('/distributions/inbox', cursor), { signal }),
  acknowledge: (id: string) =>
    apiRequest<{ acknowledged_at: string }>('/distributions/' + encodeURIComponent(id) + '/acknowledgements', { method: 'POST' }),
}
