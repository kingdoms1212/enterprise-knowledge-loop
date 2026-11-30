// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
import { apiRequest } from '../../../common/api/client'

export type TargetDepartment = { id: string; name: string; parentId: string | null }
export type DistributionRule = { version_id: string; department_ids: string[]; include_descendants: boolean
  excluded_department_ids: string[] }
export type DistributionPreview = {
  departments: { id: string; name: string; withinScope: boolean; people: number; readable: number; outOfScope: number
    clearanceShort: number }[]
  people: number; readable: number; outOfScope: number; clearanceShort: number
}

/** Manual distribution (design 3.8): targets are a notification, recipients still need READ when delivered. */
export const distributionApi = {
  departments: (signal?: AbortSignal) => apiRequest<TargetDepartment[]>('/distributions/departments', { signal }),
  preview: (rule: DistributionRule, signal?: AbortSignal) =>
    apiRequest<DistributionPreview>('/distributions/preview', { method: 'POST', body: rule, signal }),
  create: (rule: DistributionRule & { reason: string; ack_required: boolean }, idempotencyKey: string) =>
    apiRequest<{ distribution_id: string }>('/distributions', { method: 'POST', body: rule, idempotencyKey }),
}
