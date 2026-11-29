import { useEffect, useState } from 'react'
import { apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { LoadingState, Notice } from '../../../common/components/Feedback'
import styles from '../../../common/components/Workspace.module.css'
import { voiceApi } from '../api/voiceApi'

export function VoiceRawDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const [raw, setRaw] = useState<{ title: string | null; body: string }>()
  const [error, setError] = useState('')
  useEffect(() => {
    const controller = new AbortController()
    voiceApi.raw(id, controller.signal).then((value) => {
      if (!controller.signal.aborted) setRaw(value)
    }).catch((problem: unknown) => {
      if (!controller.signal.aborted) setError(apiErrorMessage(problem))
    })
    return () => controller.abort()
  }, [id])

  return <Dialog open title="VOC 원문" onClose={onClose}>
    <div className={styles.body}>
      {error ? <Notice tone="danger" announce>{error}</Notice> : raw ? <>
        <p className={styles.title}>{raw.title ?? '제목 없음'}</p>
        <p className={styles.text}>{raw.body}</p>
      </> : <LoadingState label="원문 조회 중" />}
      <div className={styles.formActions}><Button onClick={onClose}>닫기</Button></div>
    </div>
  </Dialog>
}
