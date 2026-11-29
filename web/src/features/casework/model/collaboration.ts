import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Session } from '../../session/api/sessionApi'
import { workspaceKey } from '../../session/model/session'
import { collaborationApi } from '../api/collaborationApi'

export function useRequestedTasks(session: Session, caseId: string) {
  return useQuery({ queryKey: [...workspaceKey(session), 'casework', 'tasks', caseId],
    queryFn: ({ signal }) => collaborationApi.requested(caseId, signal), refetchInterval: 15_000 })
}

export function useReceivedTasks(session: Session) {
  return useQuery({ queryKey: [...workspaceKey(session), 'casework', 'received'],
    queryFn: ({ signal }) => collaborationApi.received(signal), refetchInterval: 15_000 })
}

export function useTaskRecords(session: Session, taskId: string, enabled: boolean) {
  return useQuery({ queryKey: [...workspaceKey(session), 'casework', 'records', taskId],
    queryFn: ({ signal }) => collaborationApi.records(taskId, signal), enabled, refetchInterval: 15_000 })
}

export function useCollaborationCommand<T>(session: Session, run: (input: T) => Promise<unknown>) {
  const client = useQueryClient()
  return useMutation({
    gcTime: 0,
    mutationFn: run,
    onSettled: () => client.invalidateQueries({ queryKey: [...workspaceKey(session), 'casework'] }),
  })
}
