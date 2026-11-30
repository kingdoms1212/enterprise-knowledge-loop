// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { ApiError, apiErrorMessage } from '../../../common/api/client'
import { Button } from '../../../common/components/Button'
import { Dialog } from '../../../common/components/Dialog'
import { Notice } from '../../../common/components/Feedback'
import { FormField, TextInput } from '../../../common/components/Fields'
import type { Session } from '../../session/api/sessionApi'
import { useMutation } from '@tanstack/react-query'
import { issueApi } from '../api/issueApi'

export function IssueImportDialog({ session, department, onClose, onDone }: {
  session: Session; department: { id: string; name: string }
  onClose: () => void; onDone: (result: { accepted_count: number; duplicate_count: number }) => void
}) {
  void session
  const mutation = useMutation({ mutationFn: ({ file, department, key }: { file: File; department: string; key: string }) =>
    issueApi.importCsv(file, department, key) })
  const [error, setError] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const attempt = useRef<{ file: File; key: string } | null>(null)

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (!file || file.size === 0 || file.size > 512 * 1024) {
      setError('512 KiB 이하의 UTF-8 CSV 파일을 선택해 주세요.')
      return
    }
    if (attempt.current?.file !== file) attempt.current = { file, key: crypto.randomUUID() }
    setError('')
    try {
      const result = await mutation.mutateAsync({ file, department: department.id, key: attempt.current.key })
      onDone(result)
    } catch (problem) {
      if (problem instanceof ApiError && (problem.status === 400 || problem.status === 422)) {
        setError('CSV 열, 날짜 형식과 각 행의 필수 값을 확인해 주세요.')
      } else {
        setError(apiErrorMessage(problem, '중복 접수 또는 요청 충돌이 발생했습니다. 파일을 확인해 주세요.'))
      }
    }
  }

  return <Dialog open title="VOC CSV 반입" onClose={() => { if (!mutation.isPending) onClose() }}>
    <form className="form-stack" onSubmit={submit}>
      <p>접수 부서 {department.name}</p>
      <p>UTF-8 CSV, 최대 100행과 512 KiB까지 반입합니다. 중복 행은 건너뛰고, 형식이 잘못된 행이 있으면 전체 반입을 취소합니다.</p>
      <p>필수 열은 <code>title, body, product_code, received_at</code>입니다.
        접수 시각은 <code>2026-01-01T09:00:00+09:00</code> 형식으로 입력해 주세요.</p>
      <FormField id="voice-csv" label="CSV 파일" required>
        {(props) => <TextInput {...props} type="file" accept=".csv,text/csv" required disabled={mutation.isPending}
          onChange={(event) => { setFile(event.target.files?.[0] ?? null); setError('') }} />}
      </FormField>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="form-actions">
        <Button disabled={mutation.isPending} onClick={onClose}>취소</Button>
        <Button type="submit" variant="primary" busy={mutation.isPending} busyLabel="반입 중">반입</Button>
      </div>
    </form>
  </Dialog>
}
