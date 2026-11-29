import { useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { Notice } from '../../../common/components/Feedback'
import { FormField, Textarea, TextInput } from '../../../common/components/Fields'
import styles from '../../../common/components/Workspace.module.css'
import { workspaceKey } from '../../session/model/session'
import type { Session } from '../../session/api/sessionApi'
import { caseApi } from '../api/caseApi'
import type { CaseDetail } from '../api/caseApi'

export function CaseKnowledgeDialog({ session, detail, close }: { session: Session; detail: CaseDetail; close: () => void }) {
  const navigate = useNavigate()
  const client = useQueryClient()
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const attempt = useRef<{ body: string; key: string } | null>(null)
  return <Dialog open title="Case 지식 초안" onClose={() => { if (!pending) close() }}>
    <form className={styles.form} onSubmit={async (event) => {
      event.preventDefault()
      if (pending) return
      const data = new FormData(event.currentTarget)
      const title = String(data.get('title') ?? '').trim()
      const applicability = String(data.get('scope') ?? '').trim()
      if (!title) { setError('제목을 입력해 주세요.'); return }
      const input = { title, applicability: applicability || null, expected_version: detail.rowVersion }
      const body = JSON.stringify(input)
      if (attempt.current?.body !== body) attempt.current = { body, key: crypto.randomUUID() }
      setPending(true)
      setError('')
      try {
        const draft = await caseApi.createKnowledge(detail.work.id, input, attempt.current.key)
        await client.invalidateQueries({ queryKey: workspaceKey(session) })
        navigate('/knowledge?version=' + encodeURIComponent(draft.versionId))
      } catch (problem) {
        setError(apiErrorMessage(problem, 'Case의 최신 상태와 지식화 가능 여부를 확인해 주세요.'))
      } finally { setPending(false) }
    }}>
      <FormField id="case-knowledge-title" label="제목" required>
        {(props) => <TextInput {...props} name="title" defaultValue={detail.work.title} maxLength={255} required />}
      </FormField>
      <FormField id="case-knowledge-scope" label="적용 조건" required={detail.work.closeType === 'NO_REPLY_NEEDED' && !detail.outcome}>
        {(props) => <Textarea {...props} name="scope" maxLength={2000}
          required={detail.work.closeType === 'NO_REPLY_NEEDED' && !detail.outcome} />}
      </FormField>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className={styles.formActions}><Button onClick={close} disabled={pending}>닫기</Button>
        <Button type="submit" variant="primary" busy={pending}>초안 열기</Button></div>
    </form>
  </Dialog>
}
