// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
import { apiRequest } from '../../../common/api/client'

export type Session = {
  organizationId: string
  accountId: string
  employmentId: string
  employeeNumber: string
  displayName: string
  assignmentId: string | null
  contextRevision: number
}
export type Assignment = { id: string; departmentId: string; departmentName: string; assignmentType: string }
export type Credentials = { organization_id: string; employee_number: string; password: string }

export const localDemoLoginEnabled = import.meta.env.DEV && import.meta.env.EKL_LOCAL_DEMO_LOGIN === true

export function isLocalDemoLogin(credentials: Credentials) {
  return localDemoLoginEnabled && credentials.organization_id === '1'
    && credentials.employee_number === '1' && credentials.password === '1'
}

export const sessionApi = {
  current: (signal?: AbortSignal) => apiRequest<Session>('/me', { signal }),
  assignments: (signal?: AbortSignal) => apiRequest<Assignment[]>('/me/assignments', { signal }),
  login: (credentials: Credentials) => isLocalDemoLogin(credentials)
    ? apiRequest<Session>('/local-demo/session', { method: 'POST' })
    : apiRequest<Session>('/sessions', { method: 'POST', body: credentials }),
  selectAssignment: (assignment: string, revision: number) => apiRequest<Session>('/sessions/current/assignment', {
    method: 'PUT', body: { assignment_id: assignment, expected_revision: revision },
  }),
  logout: () => apiRequest<void>('/sessions/current', { method: 'DELETE' }),
}
