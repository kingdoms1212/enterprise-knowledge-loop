// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S051] 2026-12-09 검색 검증(추적) 화면
import { apiRequest } from '../../../common/api/client'
import type { PolicyEdit } from '../../documents/api/policyApi'

export type Job = { id: string; resourceId: string; resourceType: string; event: string; state: string; attempts: number; error: string | null; createdAt: string }
export type Distribution = { id: string; version: string; state: string; trigger: string; delivered: number; failed: number; acknowledged: number; createdAt: string }
export type Operations = { canRetry: boolean; jobs: Job[]; distributions: Distribution[] }
export type PolicyRequest = { id: string; resourceId: string; type: string; reason: string; state: string; version: number; edit?: PolicyEdit; move?: { target_folder_id?: string } }
export type Department = { id: string; name: string }
export type Succession = { id: string; source: string; successor: string; state: string; version: number; effectiveAt: string; resources: number | null; highClass: number | null }
export type SuccessionDashboard = { events: Succession[]; departments: Department[]; canManage: boolean; canApprovePolicy: boolean }
export type SuccessionItem = { resourceId: string; resourceType: string; classificationLevel: number | null; state: string }
export type Pipeline = { id: string; code: string; backend: string }
export type Run = { id: string; pipeline: string; task: string; split: string; verdict: string; leaks: number | null; securityPassed: boolean | null; metrics: string | null; criteria: string | null }
export type Activation = { id: string; version: string; previous: string | null; kind: string; reason: string; time: string }
export type Coverage = { pipeline: string; total: number; keywordReady: number; vectorReady: number }
export type EvalSet = { id: string; task: string; split: string; version: number; items: number }
export type FeedbackCandidate = { id: string; rating: string; reason_code: string | null; reason: string | null
  created_at: string; author: string; request_status: string; outcome_reason: string | null; retrieval_config: string | null
  promoted: boolean }
export type PipelineDashboard = { active: string | null; pipelines: Pipeline[]; runs: Run[]; history: Activation[]
  coverage: Coverage[]; sets: EvalSet[]; feedback: FeedbackCandidate[] }

export type RagSummary = {
  id: string; createdAt: string; requester: string; status: string; reason: string | null; config: string | null
  latencyMs: number | null; retrieved: number; reranked: number; context: number; cited: number
}
export type RagSource = {
  stage: 'RETRIEVED' | 'RERANKED' | 'CONTEXT' | 'CITED'; rank: number; score: number | null; keywordRank: number | null
  vectorRank: number | null; citationKey: string | null; chunkRef: string; resourceType: string; readable: boolean
  title: string | null; versionNumber: number | null; snippet: string | null
  /** GraphRAG로 찾은 후보의 거리(1 = 검색 결과와 같은 대상을 언급). 검색으로 찾았으면 null */
  graphHops?: number | null
  /** [S077] 근거 경로. complete가 false면 보는 사람이 못 읽는 자료가 섞여 이름 없이 관계 수만 */
  path?: { complete: boolean; seedTitle: string | null; via: string | null; relations: string[] | null
    reached: string | null; hops: number } | null
}
export type RagTrace = {
  summary: RagSummary; pipeline: string; policyEpoch: number; filterAclCount: number | null
  stageMs: Record<string, number>; generationMode: string | null; flags: string[]
  inputTokens: number | null; outputTokens: number | null; sources: RagSource[]
}

export type EmergencyAccess = {
  id: string; resourceId: string; resourceType: string; ownerDepartment: string | null; classification: number | null
  requester: string; reason: string; minutes: number; state: string; expired: boolean; createdAt: string
  expiresAt: string | null; decisionReason: string | null; revokeReason: string | null; rowVersion: number
  canDecide: boolean; canRevoke: boolean; canCancel: boolean
}
export type NoReaderItem = {
  id: string; resourceId: string; resourceType: string; ownerDepartment: string | null; classification: number | null
  detectedBy: string; detectedAt: string; title: string | null; canRequestEmergency: boolean
}

export const operationsApi = {
  capabilities: (signal?: AbortSignal) => apiRequest<{ operations: boolean }>('/operations/capabilities', { signal }),
  jobs: (signal?: AbortSignal) => apiRequest<Operations>('/operations', { signal }),
  policies: (signal?: AbortSignal) => apiRequest<PolicyRequest[]>('/policy-change-requests', { signal }),
  succession: (signal?: AbortSignal) => apiRequest<SuccessionDashboard>('/org-change-events', { signal }),
  items: (id: string, signal?: AbortSignal) => apiRequest<SuccessionItem[]>('/org-change-events/' + id + '/manual-items', { signal }),
  pipelines: (signal?: AbortSignal) => apiRequest<PipelineDashboard>('/pipelines', { signal }),
  emergency: (signal?: AbortSignal) => apiRequest<EmergencyAccess[]>('/emergency-access-requests', { signal }),
  noReaders: (signal?: AbortSignal) => apiRequest<NoReaderItem[]>('/admin/no-reader-items', { signal }),
  ragRequests: (status: string, signal?: AbortSignal) =>
    apiRequest<RagSummary[]>('/rag-requests?limit=100' + (status ? '&status=' + status : ''), { signal }),
  ragTrace: (id: string, signal?: AbortSignal) => apiRequest<RagTrace>('/rag-requests/' + id, { signal }),
}

export function operationsCommand(path: string, body: unknown, key?: string) {
  return apiRequest(path, { method: 'POST', body, idempotencyKey: key })
}
