// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { zodResolver } from '@hookform/resolvers/zod'
import { useForm } from 'react-hook-form'
import { Navigate, useNavigate } from 'react-router-dom'
import { z } from 'zod'
import { ApiError, apiErrorMessage } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { LoadingState, Notice } from '../../common/components/Feedback'
import { FormField, TextInput } from '../../common/components/Fields'
import { uuidPattern } from '../../common/utils/uuid'
import { isLocalDemoLogin, localDemoLoginEnabled } from '../../features/session/api/sessionApi'
import { useSession, useSessionActions } from '../../features/session/model/session'
import { AuthShell } from '../auth/AuthShell'

const credentialsSchema = z.object({
  organization_id: z.string().trim(),
  employee_number: z.string().trim().min(1, '사번을 입력해 주세요.'),
  password: z.string().min(1, '비밀번호를 입력해 주세요.'),
}).refine((credentials) => uuidPattern.test(credentials.organization_id) || isLocalDemoLogin(credentials), {
  path: ['organization_id'],
  message: '조직 ID를 UUID 형식으로 입력해 주세요.',
})

/** Step 1 of design 01. */
export function LoginPage() {
  const session = useSession()
  const actions = useSessionActions()
  const navigate = useNavigate()
  const { register, handleSubmit, setError, formState: { errors, isSubmitting } } = useForm<z.infer<typeof credentialsSchema>>({
    resolver: zodResolver(credentialsSchema),
    defaultValues: { organization_id: import.meta.env.VITE_ORGANIZATION_ID ?? '', employee_number: '', password: '' },
  })

  async function login(credentials: z.infer<typeof credentialsSchema>) {
    try {
      const context = await actions.login(credentials)
      navigate(context.assignmentId ? '/' : '/assignments', { replace: true })
    } catch (error) {
      const message = error instanceof ApiError && error.status === 401
        ? '조직 ID, 사번과 비밀번호를 확인해 주세요.' : apiErrorMessage(error)
      setError('root', { message })
    }
  }

  if (session.data && !session.isError) return <Navigate replace to={session.data.assignmentId ? '/' : '/assignments'} />

  return <AuthShell title="사번 로그인" step="login">
    <p className="card__meta">{localDemoLoginEnabled
      ? '로컬 시연은 세 항목에 각각 1을 입력하세요.' : '조직 계정의 정보로 접속해 주세요.'}</p>
    {session.isPending
      ? <LoadingState label="세션 확인 중" />
      : <form className="stack" noValidate onSubmit={handleSubmit(login)}>
          <FormField label="조직 ID" id="organization-id" required error={errors.organization_id?.message}>
            {(props) => <TextInput {...props} {...register('organization_id')} autoComplete="organization" required />}
          </FormField>
          <FormField label="사번" id="employee-number" required error={errors.employee_number?.message}>
            {(props) => <TextInput {...props} {...register('employee_number')} autoComplete="username" required />}
          </FormField>
          <FormField label="비밀번호" id="password" required error={errors.password?.message}>
            {(props) => <TextInput {...props} {...register('password')} type="password" autoComplete="current-password" required />}
          </FormField>
          {errors.root?.message && <Notice tone="danger" announce>{errors.root.message}</Notice>}
          <Button variant="primary" type="submit" busy={isSubmitting} busyLabel="로그인 중">로그인</Button>
        </form>}
  </AuthShell>
}
