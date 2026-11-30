// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S038] 2026-11-30 추가 배포 공유 범위 안내와 실제 연동 점검 확장
import { useQuery } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { Chip, LoadingState, Notice } from '../../../common/components/Feedback'
import { distributionApi } from '../api/distributionApi'
import type { DistributionRule } from '../api/distributionApi'

/**
 * Additional distribution of a published version (design 3.8.3). The person picks target departments, optionally
 * their sub-departments, and departments to leave out; the preview shows head counts only, never names.
 */
export function DistributionDialog({ versionId, onClose, onDone }: { versionId: string; onClose: () => void; onDone: () => void }) {
  const departments = useQuery({ queryKey: ['distribution-departments'], queryFn: ({ signal }) => distributionApi.departments(signal) })
  const [targets, setTargets] = useState<string[]>([])
  const [excluded, setExcluded] = useState<string[]>([])
  const [descendants, setDescendants] = useState(false)
  const [reason, setReason] = useState('')
  const [ack, setAck] = useState(true)
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const key = useRef<{ signature: string; value: string } | null>(null)
  const rule: DistributionRule = { version_id: versionId, department_ids: targets, include_descendants: descendants,
    excluded_department_ids: excluded }
  const preview = useQuery({ queryKey: ['distribution-preview', rule], enabled: targets.length > 0,
    queryFn: ({ signal }) => distributionApi.preview(rule, signal) })

  const outside = (preview.data?.departments ?? []).filter((item) => !item.withinScope && targets.includes(item.id))
    .map((item) => item.name)
  const toggle = (list: string[], set: (next: string[]) => void, id: string, other: string[], setOther: (next: string[]) => void) => {
    set(list.includes(id) ? list.filter((item) => item !== id) : [...list, id])
    if (other.includes(id)) setOther(other.filter((item) => item !== id))
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!targets.length) { setError('배포할 부서를 하나 이상 골라 주세요.'); return }
    if (!reason.trim()) { setError('배포 사유를 입력해 주세요.'); return }
    const body = { ...rule, reason: reason.trim(), ack_required: ack }
    const signature = JSON.stringify(body)
    if (key.current?.signature !== signature) key.current = { signature, value: crypto.randomUUID() }
    setPending(true); setError('')
    try { await distributionApi.create(body, key.current.value); onDone() }
    catch (failure) { setError(apiErrorMessage(failure, '이미 배포 중인 부서가 있거나 승인된 공유 범위 밖입니다.')) }
    finally { setPending(false) }
  }

  return <Dialog open title="추가 배포" onClose={() => { if (!pending) onClose() }}>
    <form className="form-stack" onSubmit={(event) => void submit(event)} noValidate>
      {departments.isPending ? <LoadingState label="부서 목록 조회 중" />
        : departments.isError ? <Notice tone="danger">{apiErrorMessage(departments.error)}</Notice>
        : <div className="table-scroll"><table className="ledger-table">
          <caption className="sr-only">배포 대상 부서</caption>
          <thead><tr><th scope="col">부서</th><th scope="col">대상</th><th scope="col">제외</th></tr></thead>
          <tbody>{departments.data.map((department) => <tr key={department.id}>
            <td>{department.name}</td>
            <td><input type="checkbox" aria-label={department.name + ' 대상'} checked={targets.includes(department.id)}
              onChange={() => toggle(targets, setTargets, department.id, excluded, setExcluded)} /></td>
            <td><input type="checkbox" aria-label={department.name + ' 제외'} checked={excluded.includes(department.id)}
              onChange={() => toggle(excluded, setExcluded, department.id, targets, setTargets)} /></td>
          </tr>)}</tbody>
        </table></div>}
      <label className="check-label"><input type="checkbox" checked={descendants} onChange={(event) => setDescendants(event.target.checked)} />
        <span>하위 부서 포함</span></label>
      {preview.data && <div className="callout callout--neutral" aria-live="polite">
        <div className="stack">
          <strong className="board-row__title">받는 사람 미리보기 (인원 수만 표시)</strong>
          <span className="card__meta">열람 가능 {preview.data.readable}명 · 공유 범위 밖 {preview.data.outOfScope}명
            · 보안 등급 미달 {preview.data.clearanceShort}명</span>
          <div className="row-inline">{preview.data.departments.map((item) => <Chip key={item.id}
            tone={item.withinScope ? 'neutral' : 'warning'}>{item.name} {item.readable}명{item.withinScope ? '' : ' · 범위 밖'}</Chip>)}</div>
        </div>
      </div>}
      {preview.isError && <Notice tone="danger">{apiErrorMessage(preview.error)}</Notice>}
      {outside.length > 0 && <Notice tone="warning">승인된 공유 범위 밖 부서({outside.join(', ')})에는 배포할 수 없습니다.
        공유 범위를 넓히려면 권한 변경 승인이 먼저 필요합니다.</Notice>}
      <div className="field-group">
        <label htmlFor="distribution-reason" className="field-label">배포 사유<span className="field-req" aria-hidden="true">*</span></label>
        <input id="distribution-reason" className="text-input" value={reason} maxLength={2000} onChange={(event) => setReason(event.target.value)} />
      </div>
      <label className="check-label"><input type="checkbox" checked={ack} onChange={(event) => setAck(event.target.checked)} />
        <span>열람 확인 요청</span></label>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions">
        <Button onClick={onClose} disabled={pending}>취소</Button>
        <Button type="submit" variant="primary" busy={pending} disabled={outside.length > 0}>배포</Button>
      </div>
    </form>
  </Dialog>
}
