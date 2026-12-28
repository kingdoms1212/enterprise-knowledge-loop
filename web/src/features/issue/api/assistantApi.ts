// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미 API
import { apiRequest } from '../../../common/api/client'

export type AssistantResult = { key: string; kind: 'DOCUMENT' | 'KNOWLEDGE_VERSION' | 'ISSUE'; id: string | null; title: string | null }
export type AssistantStep = {
  step: number; kind: 'TOOL' | 'FINAL' | 'ERROR' | 'STOP'; tool: string | null; argument: string | null; outcome: string
  results: AssistantResult[]; flags: string[]; latency_ms: number
}
export type AssistantProposal = {
  id: string; kind: 'DECISION' | 'KNOWLEDGE' | 'TRIAGE'; before: Record<string, unknown>; after: Record<string, unknown>
  reason: string; evidence: AssistantResult[]; state: 'PROPOSED' | 'APPROVED' | 'REJECTED' | 'STALE'; decision_note: string | null
}
export type AssistantRun = {
  id: string; state: 'RUNNING' | 'PROPOSED' | 'NO_PROPOSAL' | 'STOPPED' | 'FAILED'; stop_reason: string | null; steps: number
  model: string | null; prompt_version: string; started_at: string; finished_at: string | null; history: AssistantStep[]
  proposal: AssistantProposal | null
}
export type AssistantRuns = { enabled: boolean; runs: AssistantRun[] }
export type AssistantDecided = { proposal_id: string; state: string }

const runs = (issue: string) => '/issues/' + encodeURIComponent(issue) + '/assistant-runs'
const proposal = (id: string, command: string) => '/assistant-proposals/' + encodeURIComponent(id) + '/' + command

export const assistantApi = {
  runs: (issue: string, signal?: AbortSignal) => apiRequest<AssistantRuns>(runs(issue), { signal }),
  run: (issue: string) => apiRequest<AssistantRun>(runs(issue), { method: 'POST' }),
  approve: (id: string, handler?: string) =>
    apiRequest<AssistantDecided>(proposal(id, 'approve'), { method: 'POST', body: handler ? { handler_id: handler } : {} }),
  reject: (id: string, reason: string) => apiRequest<AssistantDecided>(proposal(id, 'reject'), { method: 'POST', body: { reason } }),
}
