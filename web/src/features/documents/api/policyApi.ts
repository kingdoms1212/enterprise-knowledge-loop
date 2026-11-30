// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
import { apiRequest } from '../../../common/api/client'

export type ResourceKind = 'documents' | 'document-folders'
export type PolicyRule = { principalId: string; action: string; effect: 'ALLOW' | 'DENY'; validFrom?: string | null; expiresAt?: string | null }
export type PolicyEdit = { add: PolicyRule[]; remove: PolicyRule[]; detach: boolean }
export type PolicyView = {
  version: number; rowVersion: number; origin: string; canEdit: boolean
  rules: PolicyRule[]; principals: { id: string; label: string; kind: string }[]
  destinations: { id: string; name: string }[]
}
export type PolicyPreview = {
  direction: string; hash: string; folders: number; documents: number; inheritedExceptions: number; independentOverrides: number
}
type Result = { id: string; requestId: string | null; version: number }
function path(kind: ResourceKind, id: string) { return '/' + kind + '/' + encodeURIComponent(id) }
export const policyApi = {
  view: (kind: ResourceKind, id: string, signal?: AbortSignal) =>
    apiRequest<PolicyView>(path(kind, id) + '/policy-rules', { signal }),
  preview: (kind: ResourceKind, id: string, body: PolicyEdit) =>
    apiRequest<PolicyPreview>(path(kind, id) + '/policy-rules/preview', { method: 'POST', body }),
  apply: (kind: ResourceKind, id: string, body: { edit: PolicyEdit; reason: string; preview_hash: string; expected_version: number }) =>
    apiRequest<Result>(path(kind, id) + '/policy-rules/changes', { method: 'POST', body }),
  move: (kind: ResourceKind, id: string, body: { target_folder_id: string | null; reason: string; expected_version: number; keep_override: boolean }) =>
    apiRequest<Result>(path(kind, id) + '/move', { method: 'POST', body }),
}
