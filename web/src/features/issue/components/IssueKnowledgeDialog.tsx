// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { Notice } from '../../../common/components/Feedback'
import { FormField, Textarea, TextInput } from '../../../common/components/Fields'
import { workspaceKey } from '../../session/model/session'
import type { Session } from '../../session/api/sessionApi'
import { issueApi } from '../api/issueApi'
import type { IssueDetail } from '../api/issueApi'

export function IssueKnowledgeDialog({ session, detail, close }: { session: Session; detail: IssueDetail; close: () => void }) {
  const navigate = useNavigate()
  const client = useQueryClient()
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const attempt = useRef<{ body: string; key: string } | null>(null)
  return <Dialog open title="지식 초안 만들기" onClose={() => { if (!pending) close() }}>
    <form className="form-stack" onSubmit={async (event) => {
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
        const draft = await issueApi.requestKnowledgeDraft(detail.issue.id, title, applicability, detail.rowVersion, attempt.current.key)
        await client.invalidateQueries({ queryKey: workspaceKey(session) })
        navigate('/knowledge?version=' + encodeURIComponent(draft.versionId))
      } catch (problem) {
        setError(apiErrorMessage(problem, '이슈의 최신 상태와 지식화 가능 여부를 확인해 주세요.'))
      } finally { setPending(false) }
    }}>
      <FormField id="case-knowledge-title" label="제목" required>
        {(props) => <TextInput {...props} name="title" defaultValue={detail.issue.title ?? ''} maxLength={255} required />}
      </FormField>
      <FormField id="case-knowledge-scope" label="적용 조건" required={detail.issue.closeType === 'NO_REPLY_NEEDED' && !detail.outcome}>
        {(props) => <Textarea {...props} name="scope" maxLength={2000}
          required={detail.issue.closeType === 'NO_REPLY_NEEDED' && !detail.outcome} />}
      </FormField>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions"><Button onClick={close} disabled={pending}>닫기</Button>
        <Button type="submit" variant="primary" busy={pending}>초안 열기</Button></div>
    </form>
  </Dialog>
}
