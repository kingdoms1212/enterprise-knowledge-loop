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
