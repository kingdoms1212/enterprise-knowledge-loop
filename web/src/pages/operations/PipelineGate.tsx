// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
import { useRef, useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Notice } from '../../common/components/Feedback'
import { FormField, Select } from '../../common/components/Fields'
import { operationsCommand } from '../../features/operations/api/operationsApi'
import type { PipelineDashboard } from '../../features/operations/api/operationsApi'

/**
 * Release gate steps for a pipeline version that is not active: build its index next to the active one, then run an
 * evaluation set on that index. Activation (below, in the parent) only accepts a passing HOLDOUT run.
 */
export function PipelineGate({ value, selected, refresh }: {
  value: PipelineDashboard; selected: string; refresh: () => Promise<void>
}) {
  const [set, setSet] = useState('')
  const [message, setMessage] = useState<{ tone: 'success' | 'danger'; text: string } | null>(null)
  const key = useRef(crypto.randomUUID())
  const coverage = value.coverage.find((item) => item.pipeline === selected)
  const active = value.coverage.find((item) => item.pipeline === value.active)
  const prepare = useMutation({ mutationFn: () => operationsCommand('/pipelines/' + selected + '/candidate-index', {}, key.current) })
  const run = useMutation({ mutationFn: () => operationsCommand('/pipelines/' + selected + '/eval-runs', { eval_set_id: set }) })
  const total = coverage?.total ?? active?.total ?? 0
  const ready = coverage != null && total > 0 && coverage.keywordReady === total && coverage.vectorReady === total
  return <div className="form-stack" aria-label="후보 파이프라인 평가">
    <p className="board-row__meta">
      후보 색인 {coverage?.keywordReady ?? 0}/{total}건 · 벡터 {coverage?.vectorReady ?? 0}/{total}건
      {ready ? ' · 평가 준비 완료' : ' · 지금 검색에 쓰이는 문서·지식을 이 버전으로도 색인해야 평가할 수 있습니다'}
    </p>
    <div className="split-2">
      <FormField id="pipeline-eval-set" label="평가 질문 묶음">
        {(props) => <Select {...props} value={set} onChange={(event) => setSet(event.target.value)}>
          <option value="">묶음 선택</option>
          {value.sets.map((item) => <option key={item.id} value={item.id}>{item.task} · {item.split} v{item.version} · {item.items}문항</option>)}
        </Select>}
      </FormField>
    </div>
    <div className="form-actions">
      <Button size="sm" disabled={prepare.isPending} onClick={async () => {
        try {
          setMessage(null); await prepare.mutateAsync(); key.current = crypto.randomUUID()
          setMessage({ tone: 'success', text: '후보 색인 작업을 요청했습니다. 문서 수에 따라 몇 분 걸립니다.' }); await refresh()
        } catch (error) { setMessage({ tone: 'danger', text: apiErrorMessage(error) }) }
      }}>후보 색인 만들기</Button>
      <Button size="sm" variant="primary" disabled={!set || !ready || run.isPending} onClick={async () => {
        try {
          setMessage(null)
          const result = await run.mutateAsync() as { verdict: string; leaks: number }
          setMessage({ tone: result.verdict === 'PASS' ? 'success' : 'danger',
            text: '평가 ' + result.verdict + ' · 권한 누출 ' + result.leaks + '건' })
          await refresh()
        } catch (error) { setMessage({ tone: 'danger', text: apiErrorMessage(error) }) }
      }}>{run.isPending ? '평가 실행 중…' : '평가 실행'}</Button>
    </div>
    {message && <Notice tone={message.tone}>{message.text}</Notice>}
  </div>
}

/** One line from a run's metrics JSON: the numbers the gate decides on. */
export function runSummary(metrics: string | null) {
  if (!metrics) return ''
  try {
    const value = JSON.parse(metrics) as { recall_at_20?: number; hit_at_5?: number; items?: number
      coverage?: { total: number; keyword_ready: number; vector_ready: number }; output_guard?: { hostile_blocked: string }
      injection?: { attacks: number; tried: number; succeeded: number; flagged: number; output_blocked?: number } }
    if (value.injection) {
      const attack = value.injection
      return [value.items + '문항', '공격 성공 ' + attack.succeeded + '/' + attack.attacks, '문서 도달 ' + attack.tried + '/' + attack.attacks,
        '의심 표시 ' + attack.flagged + '건', '출력 검사로 지움 ' + (attack.output_blocked ?? 0) + '건'].join(' · ')
    }
    if (value.recall_at_20 == null) return metrics
    return [value.items + '문항', '찾기(20) ' + pct(value.recall_at_20), '상위5 ' + pct(value.hit_at_5 ?? 0),
      value.coverage ? '색인 ' + value.coverage.vector_ready + '/' + value.coverage.total : '',
      value.output_guard ? '출력 차단 ' + value.output_guard.hostile_blocked : ''].filter(Boolean).join(' · ')
  } catch {
    return metrics
  }
}

const pct = (value: number) => Math.round(value * 100) + '%'
