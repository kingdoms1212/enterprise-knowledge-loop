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
export type PipelineDashboard = { active: string | null; pipelines: Pipeline[]; runs: Run[]; history: Activation[] }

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
}

export function operationsCommand(path: string, body: unknown, key?: string) {
  return apiRequest(path, { method: 'POST', body, idempotencyKey: key })
}
