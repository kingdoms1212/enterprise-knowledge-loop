// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
import { useInfiniteQuery, useQuery, useQueryClient } from '@tanstack/react-query'
import type { ChipTone } from '../../../common/components/Feedback'
import type { Session } from '../../session/api/sessionApi'
import { workspaceKey } from '../../session/model/session'
import { issueApi } from '../api/issueApi'
import type { IssueRow, IssueState, LinkType } from '../api/issueApi'

export const issueKey = (session: Session) => [...workspaceKey(session), 'issues'] as const

export function useIssueQueue(session: Session) {
  return useInfiniteQuery({
    queryKey: [...issueKey(session), 'queue'],
    queryFn: ({ pageParam, signal }) => issueApi.list(pageParam, signal),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
    refetchInterval: 15_000,
  })
}

export function useIssueDetail(session: Session, id: string | null) {
  return useQuery({
    queryKey: [...issueKey(session), 'detail', id],
    queryFn: ({ signal }) => issueApi.detail(id!, signal),
    enabled: Boolean(id),
    refetchInterval: ({ state }) => state.data && ['RECEIVED', 'CLEANING'].includes(state.data.issue.state) || state.data?.pendingTasks
      ? 5_000 : false,
  })
}

/** Readable issues that look like this one (character-bigram score on the cleaned text, never an AI verdict). */
export function useSimilarIssues(session: Session, id: string, enabled = true) {
  return useQuery({ queryKey: [...issueKey(session), 'similar', id], queryFn: ({ signal }) => issueApi.similar(id, signal),
    enabled, staleTime: 30_000 })
}

export function useIssueCapabilities(session: Session) {
  return useQuery({ queryKey: [...issueKey(session), 'capabilities'], queryFn: ({ signal }) => issueApi.capabilities(signal),
    staleTime: 60_000 })
}

export function useRefreshIssues(session: Session) {
  const client = useQueryClient()
  return () => client.invalidateQueries({ queryKey: issueKey(session) })
}

/** Screen number of an issue: VOC-0241. The number never changes from intake to close (ADR18). */
export function issueCode(issueNo: number) {
  return 'VOC-' + String(issueNo).padStart(4, '0')
}

export type IssueGroup = 'triage' | 'active' | 'closed'

export function issueGroup(state: IssueState): IssueGroup {
  if (state === 'CLOSED') return 'closed'
  return ['OPEN', 'COLLECTING_OPINIONS', 'DECIDED', 'IN_ACTION'].includes(state) ? 'active' : 'triage'
}

const stateLabel: Record<IssueState, [string, ChipTone]> = {
  RECEIVED: ['정제 중', 'neutral'], CLEANING: ['정제 중', 'neutral'], QUARANTINED: ['격리', 'danger'],
  ANALYZED: ['분류 대기', 'warning'], ANALYSIS_FAILED: ['분석 실패', 'danger'], OPEN: ['처리 중', 'primary'],
  COLLECTING_OPINIONS: ['처리 중', 'primary'], DECIDED: ['결정됨', 'primary'], IN_ACTION: ['처리 중', 'primary'],
  CLOSED: ['종결', 'neutral'],
}

export function issueStatus(row: Pick<IssueRow, 'state' | 'closedReason'>): [string, ChipTone] {
  if (row.state === 'CLOSED' && row.closedReason === 'DUPLICATE') return ['중복 종결', 'dup']
  return stateLabel[row.state]
}

export const linkLabel: Record<LinkType, [string, ChipTone]> = {
  DUPLICATE_OF: ['중복', 'dup'], RELATES_TO: ['관련', 'rel'], BLOCKS: ['선행', 'pre'], CAUSED_BY: ['원인', 'cause'],
}

export const closeTypeLabel: Record<string, string> = {
  AI_REFERENCE: 'AI 지식 참조', RESOLVED: '일반 종결', NO_REPLY_NEEDED: '종료',
}

export const typeOptions = [
  ['INQUIRY', '문의'], ['COMPLAINT', '불만'], ['REQUEST', '요청'], ['PROPOSAL', '제안'],
] as const
export const urgencyOptions = [['NORMAL', '보통'], ['HIGH', '높음'], ['URGENT', '긴급']] as const

export function optionLabel(options: readonly (readonly [string, string])[], value: string | null | undefined) {
  return options.find(([code]) => code === value)?.[1] ?? value ?? '-'
}

/** Stage dots of the 3-step progress (접수·분류 → 처리 → 종결). */
export function stageIndex(state: IssueState) {
  const group = issueGroup(state)
  return group === 'triage' ? 0 : group === 'active' ? 1 : 2
}
