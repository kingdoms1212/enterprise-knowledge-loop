// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiErrorMessage, isAuthenticationError } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { Chip, EmptyState, LoadingState, Notice } from '../../common/components/Feedback'
import type { Session } from '../../features/session/api/sessionApi'
import { useAssignments, useSession, useSessionActions } from '../../features/session/model/session'
import { AuthShell } from '../auth/AuthShell'

export function AssignmentSelectionPage() {
  const { data: session } = useSession()
  if (!session) return null
  return <AssignmentSelection key={session.contextRevision} session={session} />
}

/** Step 2 of design 01: the work assignment decides which documents, issues and approvals are visible. */
function AssignmentSelection({ session }: { session: Session }) {
  const assignments = useAssignments(session)
  const actions = useSessionActions()
  const navigate = useNavigate()
  const [selected, setSelected] = useState(session.assignmentId ?? '')
  const [operation, setOperation] = useState<'select' | 'logout' | null>(null)
  const [error, setError] = useState('')

  async function select() {
    if (!selected) return
    setOperation('select')
    setError('')
    try {
      await actions.selectAssignment(selected, session)
      navigate('/', { replace: true })
    } catch (failure) {
      setError(apiErrorMessage(failure, '업무 소속이 먼저 변경되었습니다. 현재 소속을 다시 확인해 주세요.'))
    } finally {
      setOperation(null)
    }
  }

  async function logout() {
    setOperation('logout')
    setError('')
    try {
      await actions.logout()
      navigate('/login', { replace: true })
    } catch (failure) {
      setError(apiErrorMessage(failure))
    } finally {
      setOperation(null)
    }
  }

  return <AuthShell title="업무 소속 선택" step="assign">
    <p className="card__meta">{session.displayName} 님으로 인증되었습니다. 지금 일할 업무 소속을 선택하세요.
      로그인 후 상단 헤더에서도 언제든 전환할 수 있습니다.</p>
    {assignments.isPending && <LoadingState label="업무 소속 조회 중" />}
    {assignments.isError && <Notice tone="danger" announce action={<Button size="sm"
      onClick={() => isAuthenticationError(assignments.error) ? actions.refresh() : assignments.refetch()}>다시 조회</Button>}>
      {apiErrorMessage(assignments.error)}</Notice>}
    {assignments.isSuccess && assignments.data.length === 0 && <EmptyState title="선택할 수 있는 업무 소속이 없습니다."
      description="발령 상태를 조직 관리자에게 확인해 주세요." />}
    {!!assignments.data?.length && <form className="stack" onSubmit={(event) => { event.preventDefault(); void select() }}>
      <fieldset className="stack" disabled={operation !== null} style={{ border: 0, padding: 0, margin: 0 }}>
        <legend className="sr-only">유효한 발령</legend>
        {assignments.data.map((assignment) => <label key={assignment.id}
          className={'assign-card' + (selected === assignment.id ? ' is-selected' : '')}>
          <span className="row-inline">
            <input type="radio" name="assignment" value={assignment.id} checked={selected === assignment.id}
              onChange={() => setSelected(assignment.id)} required />
            <span className="flat-list__main">
              <span className="row-inline"><strong>{assignment.departmentName}</strong>
                <Chip tone={assignment.assignmentType === 'PRIMARY' ? 'primary' : 'neutral'}>
                  {assignment.assignmentType === 'PRIMARY' ? '본직' : '겸직'}</Chip></span>
            </span>
          </span>
          {assignment.id === session.assignmentId && <Chip tone="neutral">현재</Chip>}
        </label>)}
      </fieldset>
      {error && <Notice tone="danger" announce>{error}</Notice>}
      <div className="row-between">
        <span className="row-inline">
          {session.assignmentId && <Button size="sm" variant="ghost" disabled={operation !== null} onClick={() => navigate('/')}>업무로 돌아가기</Button>}
          <Button size="sm" variant="ghost" busy={operation === 'logout'} disabled={operation !== null} onClick={logout}>로그아웃</Button>
        </span>
        <Button type="submit" variant="primary" disabled={!selected || operation !== null} busy={operation === 'select'}
          busyLabel="소속 확인 중">이 소속으로 시작</Button>
      </div>
    </form>}
  </AuthShell>
}
