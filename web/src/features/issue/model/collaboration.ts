// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Session } from '../../session/api/sessionApi'
import { workspaceKey } from '../../session/model/session'
import { collaborationApi } from '../api/collaborationApi'

export function useRequestedTasks(session: Session, issueId: string) {
  return useQuery({ queryKey: [...workspaceKey(session), 'issues', 'tasks', issueId],
    queryFn: ({ signal }) => collaborationApi.requested(issueId, signal), refetchInterval: 15_000 })
}

export function useReceivedTasks(session: Session) {
  return useQuery({ queryKey: [...workspaceKey(session), 'issues', 'received'],
    queryFn: ({ signal }) => collaborationApi.received(signal), refetchInterval: 15_000 })
}

export function useTaskRecords(session: Session, taskId: string, enabled: boolean) {
  return useQuery({ queryKey: [...workspaceKey(session), 'issues', 'records', taskId],
    queryFn: ({ signal }) => collaborationApi.records(taskId, signal), enabled, refetchInterval: 15_000 })
}

export function useCollaborationCommand<T>(session: Session, run: (input: T) => Promise<unknown>) {
  const client = useQueryClient()
  return useMutation({
    gcTime: 0,
    mutationFn: run,
    onSettled: () => client.invalidateQueries({ queryKey: [...workspaceKey(session), 'issues'] }),
  })
}
