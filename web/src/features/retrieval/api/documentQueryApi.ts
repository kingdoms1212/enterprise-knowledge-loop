// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
import { apiRequest } from '../../../common/api/client'

export type DocumentQueryResponse = {
  request_id: string
  status: string
  outcome_reason: string | null
  generation_mode: string | null
  answer: string | null
  degraded?: boolean
  sources: { citation_key: string; document_id: string | null; knowledge_version_id?: string | null; title: string; version_number: number; page: number | null; paragraph: number | null
    /** [S077] 지식그래프로 찾은 자료가 질문과 이어진 길(질문한 사람이 읽을 수 있는 자료의 이름만) */
    evidence_path?: { seed_title: string; via: string; relations: string[]; reached: string | null } | null }[]
}

export function queryDocuments(question: string) {
  return apiRequest<DocumentQueryResponse>('/rag/queries', { method: 'POST', body: { question } })
}
