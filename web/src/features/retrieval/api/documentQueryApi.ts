import { apiRequest } from '../../../common/api/client'

type DocumentQueryResponse = {
  request_id: string
  status: string
  outcome_reason: string | null
  generation_mode: string | null
  answer: string | null
  degraded?: boolean
  sources: { citation_key: string; document_id: string | null; knowledge_version_id?: string | null; title: string; version_number: number; page: number | null; paragraph: number | null }[]
}

export function queryDocuments(question: string) {
  return apiRequest<DocumentQueryResponse>('/rag/queries', { method: 'POST', body: { question } })
}
