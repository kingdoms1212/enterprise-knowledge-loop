import { useEffect, useState } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { LoadingState, Notice } from '../../../common/components/Feedback'
import { issueApi } from '../api/issueApi'

export function IssueRawDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const [raw, setRaw] = useState<{ title: string | null; body: string }>()
  const [error, setError] = useState('')
  useEffect(() => {
    const controller = new AbortController()
    issueApi.raw(id, controller.signal).then((value) => {
      if (!controller.signal.aborted) setRaw(value)
    }).catch((problem: unknown) => {
      if (!controller.signal.aborted) setError(apiErrorMessage(problem))
    })
    return () => controller.abort()
  }, [id])

  return <Dialog open title="VOC 원문" onClose={onClose}>
    <div className="form-stack">
      {error ? <Notice tone="danger" announce>{error}</Notice> : raw ? <>
        <p className="board-row__title">{raw.title ?? '제목 없음'}</p>
        <pre className="raw-text">{raw.body}</pre>
      </> : <LoadingState label="원문 조회 중" />}
      <div className="form-actions"><Button onClick={onClose}>닫기</Button></div>
    </div>
  </Dialog>
}
