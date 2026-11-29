import { apiRequest } from '../../../common/api/client'

export type CaseTask = {
  id: string; caseId: string; departmentId: string; department: string; type: string; required: boolean
  status: string; note: string; completion: string | null; dueAt: string | null; assignee: string | null
  rowVersion: number; lastReason: string | null
}
export type CaseTasks = { items: CaseTask[]; canRequest: boolean; canManage: boolean; departments: { id: string; name: string }[] }
export type TaskRecords = {
  canRespond: boolean; canWrite: boolean; canAddAction: boolean
  entries: { id: string; kind: string; value: string; text: string }[]
}
export type TaskRequest = {
  department_id: string; task_type: string; required: boolean; request_note: string; due_at: string | null
}
export type TaskCommand = 'accept' | 'start' | 'complete' | 'return' | 'cancel' | 'request'

const taskPath = (id: string) => '/department-tasks/' + encodeURIComponent(id)
const casePath = (id: string) => '/cases/' + encodeURIComponent(id) + '/department-tasks'

export const collaborationApi = {
  received: (signal?: AbortSignal) => apiRequest<CaseTask[]>('/department-tasks', { signal }),
  requested: (id: string, signal?: AbortSignal) => apiRequest<CaseTasks>(casePath(id), { signal }),
  records: (id: string, signal?: AbortSignal) => apiRequest<TaskRecords>(taskPath(id) + '/records', { signal }),
  request: (id: string, body: TaskRequest, idempotencyKey: string) =>
    apiRequest(casePath(id), { method: 'POST', body, idempotencyKey }),
  transition: (task: CaseTask, command: TaskCommand, text?: string) =>
    apiRequest(taskPath(task.id) + '/' + command, { method: 'POST', body: {
      expected_version: task.rowVersion,
      ...(command === 'complete' ? { completion_note: text } : { reason: text }),
    } }),
  addRecord: (id: string, kind: 'opinions' | 'actions' | 'references', body: unknown) =>
    apiRequest(taskPath(id) + '/' + kind, { method: 'POST', body }),
}
