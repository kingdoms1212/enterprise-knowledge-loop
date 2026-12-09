// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S053] 2026-12-09 검색 검증 화면 그래프
import type { RagSource, RagTrace } from '../../features/operations/api/operationsApi'

/**
 * Charts for one search trace, drawn as plain SVG (no chart library). They use only what the trace already
 * returns: counts per stage, stage timings and positions. A source the viewer cannot read now is drawn dashed and
 * labelled without its title, the same rule as the lanes below.
 */
// stage_ms is stored as jsonb, which does not keep key order: always drawn in pipeline order.
const stageOrder = ['filter', 'embed', 'search', 'rerank', 'generate'] as const
const stageName: Record<string, string> = {
  filter: '권한 필터', embed: '질문 임베딩', search: '검색·RRF', rerank: '재정렬', generate: '생성·재확인',
}
const stageColor: Record<string, string> = {
  filter: 'var(--color-security-border)', embed: 'var(--color-ai-border)', search: 'var(--color-link-rel-border)',
  rerank: 'var(--color-warning-border)', generate: 'var(--color-link-cause-border)',
}

export function TraceCharts({ value }: { value: RagTrace }) {
  return <div className="card__body form-stack">
    <StageCounts value={value} />
    <StageTimes value={value} />
    <RankMovement value={value} />
  </div>
}

function StageCounts({ value }: { value: RagTrace }) {
  const count = (stage: RagSource['stage']) => value.sources.filter((item) => item.stage === stage).length
  const rows = [
    { label: '검색 후보 (키워드·벡터 → RRF)', count: count('RETRIEVED'), color: 'var(--color-link-rel-border)' },
    { label: count('RERANKED') ? '모델 재정렬' : '모델 재정렬 (규칙 순서 사용)', count: count('RERANKED'), color: 'var(--color-warning-border)' },
    { label: '재확인 후 LLM 문맥', count: count('CONTEXT'), color: 'var(--color-success-border)' },
    { label: '인용', count: count('CITED'), color: 'var(--color-success-ink)' },
  ]
  const max = Math.max(1, ...rows.map((row) => row.count))
  const width = 320
  return <figure className="trace-chart">
    <figcaption className="card__title">단계별 건수</figcaption>
    <svg viewBox={`0 0 680 ${rows.length * 30}`} width="680" height={rows.length * 30} role="img"
      aria-label={rows.map((row) => row.label + ' ' + row.count + '건').join(', ')}>
      {rows.map((row, index) => <g key={row.label} transform={`translate(0 ${index * 30})`}>
        <rect x="0" y="4" width={Math.max(3, (row.count / max) * width)} height="22" rx="4" fill={row.color} />
        <text x={width + 16} y="20" fontSize="13" fill="var(--color-ink-secondary)">{row.label} {row.count}건</text>
      </g>)}
    </svg>
  </figure>
}

function StageTimes({ value }: { value: RagTrace }) {
  const stages = stageOrder.filter((stage) => stage in value.stageMs)
  const total = stages.reduce((sum, stage) => sum + value.stageMs[stage], 0)
  if (!total) return null
  const width = 680
  let x = 0
  const slowest = stages.reduce((a, b) => (value.stageMs[b] > value.stageMs[a] ? b : a), stages[0])
  return <figure className="trace-chart">
    <figcaption className="card__title">단계별 시간 <span className="card__meta">합계 {total.toLocaleString()}ms</span></figcaption>
    <svg viewBox={`0 0 ${width} 34`} width={width} height="34" role="img"
      aria-label={stages.map((stage) => stageName[stage] + ' ' + value.stageMs[stage] + 'ms').join(', ')}>
      {stages.map((stage) => {
        // Every stage keeps at least a sliver so a 0 ms step is still visible next to a long generation.
        const w = Math.max(4, (value.stageMs[stage] / total) * (width - stages.length * 4))
        const bar = <g key={stage}>
          <rect x={x} y="2" width={w} height="30" fill={stageColor[stage]}><title>{stageName[stage]} {value.stageMs[stage]}ms</title></rect>
          {w > 160 && <text x={x + 10} y="22" fontSize="13" fill="var(--color-ink)">
            {stageName[stage]} {value.stageMs[stage].toLocaleString()}ms ({Math.round((value.stageMs[stage] / total) * 1000) / 10}%)</text>}
        </g>
        x += w
        return bar
      })}
    </svg>
    <p className="board-row__meta">{stages.map((stage) => stageName[stage] + ' ' + value.stageMs[stage].toLocaleString() + 'ms').join(' · ')}
      {' '}→ 가장 오래 걸린 단계: {stageName[slowest]}</p>
  </figure>
}

type Line = { ref: string; readable: boolean; label: string; cited: boolean; points: (number | null)[] }

function RankMovement({ value }: { value: RagTrace }) {
  const retrieved = value.sources.filter((item) => item.stage === 'RETRIEVED')
  if (!retrieved.length) return null
  const reranked = new Map(value.sources.filter((item) => item.stage === 'RERANKED').map((item) => [item.chunkRef, item.rank]))
  const context = new Map(value.sources.filter((item) => item.stage === 'CONTEXT').map((item) => [item.chunkRef, item.rank]))
  const cited = new Set(value.sources.filter((item) => item.stage === 'CITED').map((item) => item.chunkRef))
  const columns = ['키워드 순위', '벡터 순위', 'RRF 순위', ...(reranked.size ? ['재정렬 순위'] : []), 'LLM 문맥']
  const lines: Line[] = retrieved.map((item) => ({
    ref: item.chunkRef, readable: item.readable, cited: cited.has(item.chunkRef),
    label: '#' + item.rank + ' ' + (item.readable ? item.title ?? '제목 없음' : '열람 권한 없음'),
    points: [item.keywordRank, item.vectorRank, item.rank, ...(reranked.size ? [reranked.get(item.chunkRef) ?? null] : []),
      context.get(item.chunkRef) ?? null],
  }))
  const rows = Math.min(20, Math.max(...lines.flatMap((line) => line.points.filter((p): p is number => p != null))))
  const top = 30, step = 26, left = 40, gap = 120
  const xs = columns.map((_, index) => left + index * gap)
  const y = (rank: number) => top + (Math.min(rank, rows) - 1) * step
  const labelX = xs[xs.length - 1] + 48
  return <figure className="trace-chart">
    <figcaption className="card__title">순위 이동 <span className="card__meta">실선 = 지금 읽을 수 있는 출처, 점선 = 열람 권한 없음, ● = 인용</span></figcaption>
    <svg viewBox={`0 0 ${labelX + 260} ${top + rows * step}`} width={labelX + 260} height={top + rows * step} role="img"
      aria-label={lines.map((line) => line.label + ': ' + columns.map((c, i) => c + ' ' + (line.points[i] ?? '-')).join(', ')).join('; ')}>
      <text x={labelX} y="14" fontSize="12" fill="var(--color-ink-muted)">출처 (RRF 순위 번호)</text>
      {columns.map((column, index) => <g key={column}>
        <text x={xs[index]} y="14" fontSize="12" textAnchor="middle" fill="var(--color-ink-muted)">{column}</text>
        <line x1={xs[index]} x2={xs[index]} y1={top - 8} y2={top + (rows - 1) * step + 8} stroke="var(--color-border)" strokeDasharray="2 4" />
      </g>)}
      {Array.from({ length: rows }, (_, index) => <text key={index} x="8" y={y(index + 1) + 4} fontSize="11"
        fill="var(--color-ink-muted)">{index + 1}</text>)}
      {lines.map((line) => {
        const present = line.points.map((rank, index) => (rank == null ? null : [xs[index], y(rank)] as const))
          .filter((point): point is readonly [number, number] => point !== null)
        const color = line.readable ? 'var(--color-primary)' : 'var(--color-neutral-border)'
        const emphasis = line.points[line.points.length - 1] != null
        const rrf = line.points[2] as number
        return <g key={line.ref} opacity={emphasis ? 1 : 0.55}>
          <polyline points={present.map((point) => point.join(',')).join(' ')} fill="none" stroke={color}
            strokeWidth={emphasis ? 2.5 : 1.5} strokeDasharray={line.readable ? undefined : '5 4'} />
          {present.map((point, index) => <circle key={index} cx={point[0]} cy={point[1]} r={3} fill={color} />)}
          <text x={present[present.length - 1][0] + (line.cited ? 11 : 6)} y={present[present.length - 1][1] - 6} fontSize="11"
            fill={line.readable ? 'var(--color-primary)' : 'var(--color-ink-muted)'}>#{rrf}</text>
          {line.cited && <circle cx={xs[xs.length - 1]} cy={y(line.points[line.points.length - 1] as number)} r={7}
            fill="var(--color-success-ink)"><title>인용됨</title></circle>}
          <text x={labelX} y={y(rrf) + 4} fontSize="12" fill={line.readable ? 'var(--color-ink-secondary)' : 'var(--color-ink-muted)'}>
            {line.label.length > 30 ? line.label.slice(0, 30) + '…' : line.label}</text>
        </g>
      })}
    </svg>
  </figure>
}
