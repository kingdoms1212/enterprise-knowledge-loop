import { zodResolver } from '@hookform/resolvers/zod'
import { useRef } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { Notice } from '../../../common/components/Feedback'
import { FormField, Select, Textarea, TextInput } from '../../../common/components/Fields'
import styles from '../../../common/components/Workspace.module.css'
import { useCaseQueue } from '../../casework/model/casework'
import type { Session } from '../../session/api/sessionApi'
import type { VoiceDetail } from '../api/voiceApi'
import { useVoiceTriage } from '../model/voice'

const schema = z.object({
  type: z.enum(['INQUIRY', 'COMPLAINT', 'REQUEST', 'PROPOSAL', 'OTHER']),
  urgency: z.enum(['NORMAL', 'HIGH', 'URGENT']),
  reason: z.string().trim().max(2000),
  existingCase: z.string(),
})
type Values = z.infer<typeof schema>

export function VoiceTriageDialog({ session, detail, department, onClose, onDone }: {
  session: Session; detail: VoiceDetail; department: { id: string; name: string }
  onClose: () => void; onDone: (id: string) => void
}) {
  const activeCases = useCaseQueue(session)
  const cases = activeCases.data?.pages.flatMap((page) => page.items.filter((item) => item.state !== 'CLOSED')) ?? []
  const mutation = useVoiceTriage(session, detail.voice.id)
  const revision = useRef(detail.rowVersion)
  const previous = useRef<{ signature: string; key: string } | null>(null)
  const proposal = detail.proposal
  const suggestedType = schema.shape.type.safeParse(proposal?.type)
  const suggestedUrgency = schema.shape.urgency.safeParse(proposal?.urgency)
  const { register, handleSubmit, setError, formState: { errors, isSubmitting } } = useForm<Values>({
    resolver: zodResolver(schema), defaultValues: {
      type: suggestedType.data ?? 'INQUIRY', urgency: suggestedUrgency.data ?? 'NORMAL', reason: '', existingCase: '',
    },
  })

  async function submit(values: Values) {
    const body = { type_final: values.type, urgency_final: values.urgency,
      primary_department_id: department.id, handler_id: session.accountId,
      override_reason: values.reason || null, expected_version: revision.current,
      ...(values.existingCase ? { existing_case_id: values.existingCase } : {}) }
    if (proposal && !values.reason && (proposal.type !== values.type || proposal.urgency !== values.urgency
        || (proposal.department && proposal.department !== department.id))) {
      setError('reason', { message: '분류 제안과 다르게 확정하는 사유를 입력해 주세요.' })
      return
    }
    const signature = JSON.stringify(body)
    if (previous.current?.signature !== signature) previous.current = { signature, key: crypto.randomUUID() }
    try {
      const result = await mutation.mutateAsync({ body, key: previous.current.key })
      onDone(result.case_id)
    } catch (error) {
      setError('root', { message: apiErrorMessage(error, '분류 상태가 변경되었습니다. VOC를 다시 열어 확인해 주세요.') })
    }
  }

  return <Dialog open title="VOC 분류 확정" onClose={() => { if (!isSubmitting) onClose() }}>
    <form className={styles.form} noValidate onSubmit={handleSubmit(submit)}>
      {proposal?.mode === 'DUMMY' && <Notice>규칙 기반 더미 분류 제안입니다. 유형과 긴급도를 확인해 주세요.</Notice>}
      <p>{detail.voice.title ?? 'VOC'}</p>
      <FormField id="triage-type" label="유형" required error={errors.type?.message}>
        {(props) => <Select {...props} {...register('type')}>
          <option value="INQUIRY">문의</option><option value="COMPLAINT">불만</option><option value="REQUEST">요청</option>
          <option value="PROPOSAL">제안</option><option value="OTHER">기타</option>
        </Select>}
      </FormField>
      <FormField id="triage-urgency" label="긴급도" required error={errors.urgency?.message}>
        {(props) => <Select {...props} {...register('urgency')}>
          <option value="NORMAL">일반</option><option value="HIGH">높음</option><option value="URGENT">긴급</option>
        </Select>}
      </FormField>
      <FormField id="triage-handler" label="담당 부서·담당자">
        {(props) => <TextInput {...props} value={department.name + ' · ' + session.displayName} readOnly />}
      </FormField>
      {cases.length > 0 && <FormField id="triage-existing" label="연결할 Case" hint="현재 업무 소속이 담당하는 진행 중 Case에 연결할 수 있습니다.">
        {(props) => <Select {...props} {...register('existingCase')}>
          <option value="">새 Case 만들기</option>
          {cases.map((item) => <option key={item.id} value={item.id}>{item.title}</option>)}
        </Select>}
      </FormField>}
      {activeCases.hasNextPage && <Button onClick={() => activeCases.fetchNextPage()} busy={activeCases.isFetchingNextPage}>
        Case 더 보기
      </Button>}
      <FormField id="triage-reason" label="변경 사유" hint="AI 제안과 다르게 확정할 때 사유를 입력해 주세요." error={errors.reason?.message}>
        {(props) => <Textarea {...props} {...register('reason')} maxLength={2000} />}
      </FormField>
      {errors.root?.message && <Notice tone="danger" announce>{errors.root.message}</Notice>}
      <div className={styles.formActions}>
        <Button disabled={isSubmitting} onClick={onClose}>취소</Button>
        <Button variant="primary" type="submit" busy={isSubmitting}>분류 저장</Button>
      </div>
    </form>
  </Dialog>
}
