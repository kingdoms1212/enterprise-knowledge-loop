// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
import { useState } from 'react'
import type { ReactNode } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Chip, EmptyState, LoadingState, Notice } from '../../common/components/Feedback'
import type { ChipTone } from '../../common/components/Feedback'
import { FormField, Select } from '../../common/components/Fields'
import { formatDateTime } from '../../common/utils/dateTime'
import { operationsApi } from '../../features/operations/api/operationsApi'
import type { RagSource, RagSummary, RagTrace } from '../../features/operations/api/operationsApi'

const statuses = ['ANSWERED', 'NO_EVIDENCE', 'DENIED', 'AI_UNAVAILABLE', 'CITATION_FAILED', 'TIMEOUT', 'FAILED']
const statusLabel: Record<string, string> = {
  ANSWERED: '답변', NO_EVIDENCE: '근거 없음', DENIED: '권한 변경으로 차단', AI_UNAVAILABLE: 'AI 사용 불가',
  CITATION_FAILED: '인용 검증 실패', TIMEOUT: '시간 초과', FAILED: '실패',
}
const configLabel: Record<string, string> = {
  FTS: '키워드만 (벡터 없음)', HYBRID_RULE: '하이브리드 · 규칙 재정렬', HYBRID_MODEL: '하이브리드 · 모델 재정렬',
}
// Stored as jsonb, which does not keep key order: shown in pipeline order.
const stageLabel: Record<string, string> = {
  filter: '권한 필터', embed: '질문 임베딩', search: '검색·RRF', rerank: '재정렬', generate: '생성·재확인',
}
const tone = (status: string): ChipTone => status === 'ANSWERED' ? 'success' : status === 'DENIED' ? 'danger' : 'neutral'

/**
 * Search trace: why a question got the answer it did, stage by stage. The question was never stored; chunk title
 * and text appear only when the viewer can read the source now, and every detail view is audited.
 */
export function RagTracePanel({ queryKey }: { queryKey: readonly unknown[] }) {
  const [status, setStatus] = useState('')
  const [selected, setSelected] = useState('')
  const list = useQuery({ queryKey: [...queryKey, 'rag-requests', status],
    queryFn: ({ signal }) => operationsApi.ragRequests(status, signal), retry: false })
  const trace = useQuery({ queryKey: [...queryKey, 'rag-trace', selected], enabled: !!selected,
    queryFn: ({ signal }) => operationsApi.ragTrace(selected, signal), retry: false })
  return <>
    <section className="card">
      <div className="card__head"><h2 className="card__title">검색 요청</h2>
        <span className="card__meta">질문 원문은 저장하지 않음 · 상세 조회는 감사 기록</span></div>
      <div className="card__body form-stack">
        <FormField id="rag-status" label="결과">
          {(props) => <Select {...props} value={status} onChange={(event) => { setStatus(event.target.value); setSelected('') }}>
            <option value="">전체</option>
            {statuses.map((item) => <option key={item} value={item}>{statusLabel[item]}</option>)}
          </Select>}
        </FormField>
      </div>
      {list.isPending && <LoadingState label="검색 요청 조회 중" />}
      {list.isError && <Notice tone="danger">{apiErrorMessage(list.error, '검색 요청을 불러오지 못했습니다.')}</Notice>}
      {list.data && !list.data.length && <EmptyState title="검색 요청 없음" description="조건에 맞는 검색 요청이 없습니다." />}
      {list.data && list.data.length > 0 && <div className="table-scroll"><table className="ledger-table">
        <caption className="sr-only">검색 요청</caption>
        <thead><tr><th scope="col">시각</th><th scope="col">요청자</th><th scope="col">결과</th>
          <th scope="col">검색 구성</th><th scope="col">후보 → 재정렬 → 문맥 → 인용</th><th scope="col">지연</th><th scope="col" /></tr></thead>
        <tbody>{list.data.map((item) => <SummaryRow key={item.id} item={item} active={item.id === selected}
          onOpen={() => setSelected(item.id)} />)}</tbody>
      </table></div>}
    </section>
    {selected && trace.isPending && <LoadingState label="추적 조회 중" />}
    {selected && trace.isError && <Notice tone="danger">{apiErrorMessage(trace.error, '추적을 불러오지 못했습니다.')}</Notice>}
    {trace.data && <TraceDetail value={trace.data} />}
  </>
}

function SummaryRow({ item, active, onOpen }: { item: RagSummary; active: boolean; onOpen: () => void }) {
  return <tr className={active ? 'is-selected' : undefined}>
    <td>{formatDateTime(item.createdAt)}</td>
    <td>{item.requester}</td>
    <td><Chip tone={tone(item.status)}>{statusLabel[item.status] ?? item.status}</Chip>
      {item.reason && item.reason !== item.status && <div className="board-row__meta">{item.reason}</div>}</td>
    <td>{item.config ? configLabel[item.config] ?? item.config : '기록 없음'}</td>
    <td>{item.retrieved} → {item.reranked || '-'} → {item.context} → {item.cited}</td>
    <td>{item.latencyMs == null ? '-' : item.latencyMs + 'ms'}</td>
    <td><Button size="sm" onClick={onOpen}>추적</Button></td>
  </tr>
}

function TraceDetail({ value }: { value: RagTrace }) {
  const by = (stage: RagSource['stage']) => value.sources.filter((item) => item.stage === stage)
  const retrieved = by('RETRIEVED')
  const reranked = by('RERANKED')
  const context = by('CONTEXT')
  const cited = by('CITED')
  const before = new Map(retrieved.map((item) => [item.chunkRef, item.rank]))
  const hidden = value.sources.filter((item) => !item.readable).length
  const total = Object.values(value.stageMs).reduce((sum, ms) => sum + ms, 0)
  return <section className="card">
    <div className="card__head"><h2 className="card__title">추적 · {statusLabel[value.summary.status] ?? value.summary.status}</h2>
      <span className="card__meta">{value.pipeline} · 정책 epoch {value.policyEpoch}</span></div>
    <div className="card__body form-stack">
      <div className="row-inline">
        <Chip tone="security">검색 가능 ACL {value.filterAclCount ?? '-'}개</Chip>
        <Chip>{value.summary.config ? configLabel[value.summary.config] ?? value.summary.config : '구성 기록 없음'}</Chip>
        {value.generationMode && <Chip>생성 {value.generationMode}</Chip>}
        {value.inputTokens != null && <Chip>토큰 {value.inputTokens} / {value.outputTokens}</Chip>}
        {value.flags.map((flag) => <Chip key={flag} tone="neutral">{flag}</Chip>)}
      </div>
      {total > 0 && <div className="row-inline" aria-label="단계별 지연">
        {Object.keys(stageLabel).filter((stage) => stage in value.stageMs).map((stage) => <span key={stage}
          className="board-row__meta">{stageLabel[stage]} {value.stageMs[stage]}ms</span>)}
      </div>}
      {hidden > 0 && <Notice>지금 열람 권한이 없는 출처 {hidden}건은 제목·본문 없이 순위와 점수만 표시합니다.</Notice>}
    </div>
    <Lane title="1. 검색 후보 (키워드·벡터 → RRF)" empty="권한 범위 안에서 걸린 후보가 없습니다." items={retrieved}
      extra={(item) => <>키워드 {item.keywordRank ?? '-'} · 벡터 {item.vectorRank ?? '-'} · RRF {fmt(item.score)}</>} />
    <Lane title="2. 모델 재정렬" empty="모델 재정렬을 하지 않았습니다 (규칙 순서 사용 또는 단계 미도달)." items={reranked}
      extra={(item) => <>재정렬 점수 {fmt(item.score)} · {move(before.get(item.chunkRef), item.rank)}</>} />
    <Lane title="3. 재확인 후 LLM 문맥" empty="LLM에 전달된 문맥이 없습니다." items={context}
      extra={(item) => <>{item.citationKey}</>} />
    <Lane title="4. 인용" empty="인용된 출처가 없습니다." items={cited} extra={(item) => <>{item.citationKey}</>} />
  </section>
}

function Lane({ title, empty, items, extra }: {
  title: string; empty: string; items: RagSource[]; extra: (item: RagSource) => ReactNode
}) {
  return <div className="card__body">
    <h3 className="card__title">{title} <span className="card__meta">{items.length}건</span></h3>
    {!items.length ? <p className="board-row__meta">{empty}</p> : <ul className="flat-list">{items.map((item) =>
      <li key={item.stage + item.rank} className="flat-list__item">
        <div className="flat-list__main">
          <span className="flat-list__title">#{item.rank} {item.readable
            ? (item.title ?? '제목 없음') + (item.versionNumber != null ? ' · v' + item.versionNumber : '')
            : '열람 권한 없음'} <span className="code-id">{item.chunkRef}</span></span>
          <span className="flat-list__meta">{item.resourceType} · {extra(item)}</span>
          {item.readable && item.snippet && <span className="flat-list__meta">{item.snippet}</span>}
        </div>
      </li>)}</ul>}
  </div>
}

const fmt = (score: number | null) => score == null ? '-' : score.toFixed(4)
function move(from: number | undefined, to: number) {
  if (from == null) return '새 후보'
  if (from === to) return '순위 유지'
  return from > to ? '▲ ' + from + '위 → ' + to + '위' : '▼ ' + from + '위 → ' + to + '위'
}
