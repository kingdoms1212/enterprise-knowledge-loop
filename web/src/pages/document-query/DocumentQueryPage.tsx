// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
// [S028] 2026-11-29 유사 이슈와 피드백을 화면에 연결
// [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
// [S074] 2026-12-28 답변 속 EKL 내부 링크(문서·지식 상세)를 화면 안 링크로
import { useMutation } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { apiErrorMessage } from '../../common/api/client'
import { Chip, LoadingState, Notice } from '../../common/components/Feedback'
import { formatDateTime } from '../../common/utils/dateTime'
import { FeedbackStrip } from '../../features/feedback/components/FeedbackStrip'
import { queryDocuments } from '../../features/retrieval/api/documentQueryApi'
import type { DocumentQueryResponse } from '../../features/retrieval/api/documentQueryApi'
import type { Session } from '../../features/session/api/sessionApi'
import { useAssignments, useSession } from '../../features/session/model/session'
import { evidencePathText } from '../../features/retrieval/evidencePath'

const CITATION = /\[\s*(s\d{1,3}(?:\s*,\s*s\d{1,3})*)\s*\]/g

/** The model cites with source keys ([s1]); the evidence list is numbered [1], [2] in citation order. */
export function numberCitations(answer: string, sources: DocumentQueryResponse['sources']) {
  const order = new Map(sources.map((source, index) => [source.citation_key, index + 1]))
  return answer.replace(CITATION, (match, keys: string) => {
    const numbers = keys.split(',').map((key) => order.get(key.trim()))
    return numbers.every((number) => number != null) ? '[' + numbers.join(', ') + ']' : match
  })
}

// [S074] Core keeps only links to a detail page the reader may open; the same shape is matched here, nothing else.
const INTERNAL_LINK = /\[([^[\]\n]{1,200})\]\((\/(?:documents\?document=|knowledge\?version=|department-inbox\?version=)[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\)/g

/** Answer text with its internal links as router links; every other part stays plain text. */
export function answerParts(answer: string): Array<string | { text: string; to: string }> {
  const parts: Array<string | { text: string; to: string }> = []
  let last = 0
  for (const match of answer.matchAll(INTERNAL_LINK)) {
    const at = match.index ?? 0
    if (at > 0 && answer[at - 1] === '!') continue
    if (at > last) parts.push(answer.slice(last, at))
    parts.push({ text: match[1], to: match[2] })
    last = at + match[0].length
  }
  if (last < answer.length) parts.push(answer.slice(last))
  return parts
}

/** S06 문서·지식 질의 (design 08 evidence / no evidence / ACL changed). `?q=` comes from the header and home AI band. */
export function DocumentQueryPage() {
  const { data: session } = useSession()
  return session ? <Query session={session} /> : null
}

function Query({ session }: { session: Session }) {
  const [search, setSearch] = useSearchParams()
  const initial = search.get('q') ?? ''
  const [question, setQuestion] = useState(initial)
  const assignments = useAssignments(session)
  const department = assignments.data?.find(({ id }) => id === session.assignmentId)?.departmentName
  const query = useMutation({ mutationFn: queryDocuments })
  const asked = useRef('')
  const [askedAt, setAskedAt] = useState<string | null>(null)
  const result = query.data

  function ask(input: string) {
    if (!input || query.isPending) return
    asked.current = input
    setAskedAt(new Date().toISOString())
    query.mutate(input)
  }

  useEffect(() => {
    if (initial && asked.current !== initial) { setQuestion(initial); ask(initial) }
  }, [initial])

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const input = question.trim()
    if (!input) return
    if (input !== initial) setSearch({ q: input })
    else ask(input)
  }

  const aclChanged = result?.outcome_reason === 'ACL_CHANGED'
  const answered = result?.status === 'ANSWERED' && !aclChanged
  const noEvidence = result?.status === 'NO_EVIDENCE' && !aclChanged

  return <main className="studio-canvas">
    <section className="ai-band" aria-label="문서·지식 질의">
      <form className="ai-band__row--simple" onSubmit={submit}>
        <div>
          <label htmlFor="q-input" className="sr-only">문서·지식 질문</label>
          <input id="q-input" type="text" className="text-input" value={question} maxLength={1000}
            placeholder="문서나 지식에서 확인하고 싶은 내용을 입력하세요" onChange={(event) => setQuestion(event.target.value)} />
        </div>
        <button type="submit" className="btn btn--primary" disabled={!question.trim() || query.isPending}
          aria-busy={query.isPending || undefined}>{query.isPending ? '답변 준비 중' : '질문하기'}</button>
      </form>
      <div className="row-between">
        <span className="card__meta">{department ?? '현재 소속'} 권한으로 읽을 수 있는 게시 문서와 승인된 공식 지식만 검색해 답변합니다.</span>
        <Chip tone="ai">내부 AI · 외부 전송 없음</Chip>
      </div>
    </section>
    {query.isPending && <section className="card"><div className="card__body"><LoadingState label="근거 검색 중" /></div></section>}
    {query.isError && <Notice tone="danger" announce>{apiErrorMessage(query.error)}</Notice>}
    {answered && <section className="card" aria-labelledby="query-h1" aria-live="polite">
      <div className="card__head">
        <div className="row-inline">
          <Chip tone="ai">내부 AI 답변</Chip>
          {result.generation_mode === 'DUMMY' && <Chip tone="demo">테스트 답변</Chip>}
          <h1 id="query-h1" className="card__title">{asked.current}</h1>
        </div>
        <span className="card__meta">근거 {result.sources.length}건 확인됨{askedAt ? ' · ' + formatDateTime(askedAt) : ''}</span>
      </div>
      <div className="card__body stack">
        {result.degraded && <Notice tone="neutral">벡터 색인을 사용할 수 없는 근거에 키워드 검색을 적용했습니다.</Notice>}
        {result.outcome_reason === 'OUTPUT_BLOCKED' && <Notice tone="neutral">답변에 포함된 외부 링크나 이미지를 보안 정책에 따라 제거했습니다.</Notice>}
        <p className="refined-voc__body">{answerParts(numberCitations(result.answer ?? '', result.sources)).map((part, index) =>
          typeof part === 'string' ? part : <Link key={index} to={part.to}>{part.text}</Link>)}</p>
        {result.sources.length > 0 && <div className="stack query-sources">
          <h2 className="field-label">근거 자료</h2>
          <ul className="inspector-list">{result.sources.map((source, index) => <li key={source.citation_key} id={'ev-' + (index + 1)} className="inspector-item">
            <div className="row-inline">
              <span className="citation-ref" aria-hidden="true">[{index + 1}]</span>
              <Link className="inspector-item__title" to={source.knowledge_version_id
                ? '/department-inbox?version=' + encodeURIComponent(source.knowledge_version_id)
                : '/documents?document=' + encodeURIComponent(source.document_id ?? '')}>{source.title}</Link>
              {source.knowledge_version_id ? <Chip tone="success">공식 지식 · v{source.version_number}</Chip>
                : <Chip tone="neutral">문서 · v{source.version_number}{source.page != null ? ' · ' + source.page + '쪽' : ''}</Chip>}
            </div>
            {source.paragraph != null && <span className="inspector-item__meta">문단 {source.paragraph}</span>}
            {source.evidence_path && <span className="inspector-item__meta">연결: {evidencePathText({
              seedTitle: source.evidence_path.seed_title, via: source.evidence_path.via,
              relations: source.evidence_path.relations, reached: source.evidence_path.reached })}</span>}
          </li>)}</ul>
        </div>}
        <FeedbackStrip key={result.request_id} target="ANSWER" subject={{ rag_request_id: result.request_id }}
          question="이 답변이 업무에 도움이 되었나요?" />
      </div>
    </section>}
    {noEvidence && <section className="empty-state" aria-labelledby="no-ev-title">
      <Chip tone="neutral">근거 없음</Chip>
      <h1 id="no-ev-title" className="empty-state__title">확인된 근거가 없습니다.</h1>
      <p className="empty-state__desc">현재 검색 가능한 게시 문서나 공식 지식에서 일치하는 근거를 찾지 못했습니다.
        EKL 내부 AI는 근거가 확인되지 않은 내용을 추측해 답하지 않습니다.</p>
      <div className="row-inline">
        <Link to="/documents" className="btn btn--secondary">문서함에서 직접 찾기</Link>
        <Link to="/department-inbox" className="btn btn--secondary">부서 지식함 보기</Link>
      </div>
    </section>}
    {aclChanged && <section className="callout callout--warning" role="alert" aria-labelledby="acl-changed-title">
      <div className="stack">
        <div className="row-inline">
          <Chip tone="warning">권한 변경됨</Chip>
          <h1 id="acl-changed-title" className="card__title">열람 권한이 변경되어 이전 결과를 표시할 수 없습니다.</h1>
        </div>
        <p className="refined-voc__body">업무 소속 또는 폴더 권한이 갱신되어 검색 범위가 달라졌습니다. 현재 권한 기준으로 다시 질문해 주세요.</p>
      </div>
      <button type="button" className="btn btn--primary" onClick={() => ask(asked.current)}>다시 질문하기</button>
    </section>}
    {result && !answered && !noEvidence && !aclChanged && <Notice tone="warning" announce>
      {result.status === 'TIMEOUT' ? '답변 생성 시간이 초과되었습니다. 잠시 후 다시 질문해 주세요.'
        : '답변을 준비할 수 없습니다. 잠시 후 다시 질문해 주세요.'}</Notice>}
  </main>
}
