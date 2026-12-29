// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격: AI 제안과 사람 확정을 나란히(제안과 다르게 확정하면 사유)
import { useState } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Chip, Notice } from '../../../common/components/Feedback'
import { FormField, Select, TextInput } from '../../../common/components/Fields'
import { documentsApi } from '../api/documentsApi'
import type { DocumentCategoryView } from '../api/documentsApi'

export const categoryLabels: Record<string, string> = {
  POLICY: '규정·정책', PROCEDURE: '절차·조치 방법', INCIDENT: '사례·기록', TECHNICAL: '기술·설계', NOTICE: '공지·안내', OTHER: '기타',
}

/** Document category of design 10's properties rail: the confirmed value, the AI suggestion beside it, and the form. */
export function DocumentCategoryField({ id, value, onSaved }: { id: string; value: DocumentCategoryView | null; onSaved: () => void }) {
  const suggested = value?.suggestion?.category ?? null
  const [choice, setChoice] = useState(value?.category ?? suggested ?? '')
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)
  if (!value) return null
  const needsReason = suggested != null && choice !== '' && choice !== suggested
  const save = async () => {
    setSaving(true)
    setError('')
    try {
      await documentsApi.decideCategory(id, { category: choice, expected_category: value.category, reason: needsReason ? reason : null })
      setReason('')
      onSaved()
    } catch (failure) {
      setError(apiErrorMessage(failure))
    } finally {
      setSaving(false)
    }
  }
  return <div className="stack" aria-label="문서 성격">
    <div className="row-inline">
      {value.category ? <Chip tone="primary">{categoryLabels[value.category] ?? value.category}</Chip> : <Chip>미확정</Chip>}
      {value.suggestion && <span className="card__meta">AI 제안: {categoryLabels[value.suggestion.category] ?? value.suggestion.category}</span>}
      {value.suggestion?.flags.includes('INJECTION_SUSPECTED') && <Chip tone="warning">본문에 지시문 의심</Chip>}
    </div>
    {value.suggestion?.reason && <span className="inspector-item__meta">제안 이유: {value.suggestion.reason}</span>}
    {!value.suggestion && <span className="inspector-item__meta">파싱이 끝나면 AI가 성격을 제안합니다. 제안 없이도 확정할 수 있습니다.</span>}
    {value.overrideReason && <span className="inspector-item__meta">AI 제안과 다르게 정한 이유: {value.overrideReason}</span>}
    {value.decide && <>
      <FormField id={'category-' + id} label="성격 확정">{(control) =>
        <Select {...control} value={choice} onChange={(event) => setChoice(event.target.value)}>
          <option value="" disabled>선택</option>
          {Object.entries(categoryLabels).map(([code, label]) => <option key={code} value={code}>{label}{code === suggested ? ' (AI 제안)' : ''}</option>)}
        </Select>}
      </FormField>
      {needsReason && choice !== value.category && <FormField id={'category-reason-' + id} label="AI 제안과 다르게 정한 이유" required>{(control) =>
        <TextInput {...control} value={reason} maxLength={500} onChange={(event) => setReason(event.target.value)} />}
      </FormField>}
      <div className="row-inline">
        <Button size="sm" variant="primary" disabled={saving || choice === '' || choice === value.category || (needsReason && !reason.trim())}
          onClick={() => void save()}>성격 확정</Button>
      </div>
    </>}
    {error && <Notice tone="danger" announce>{error}</Notice>}
  </div>
}
