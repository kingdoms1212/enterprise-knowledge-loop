// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
import { useQuery } from '@tanstack/react-query'
import type { Session } from '../../session/api/sessionApi'
import { workspaceKey } from '../../session/model/session'
import { operationsApi } from '../api/operationsApi'

export function useOperationsCapabilities(session: Session) {
  return useQuery({
    queryKey: [...workspaceKey(session), 'operations', 'capabilities'],
    queryFn: ({ signal }) => operationsApi.capabilities(signal), retry: false, staleTime: 30_000,
  })
}
