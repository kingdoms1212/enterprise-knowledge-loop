// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useEffect, type ReactNode } from 'react'
import { ApiError, sessionRecheckEvent } from '../../common/api/client'
import { recheckSession } from '../../features/session/model/session'

const client = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 10_000,
      retry: (failureCount, error) => failureCount < 1 && (!(error instanceof ApiError) || error.status >= 500),
    },
  },
})

export function AppProviders({ children }: { children: ReactNode }) {
  useEffect(() => {
    const recheck = () => { void recheckSession(client) }
    sessionRecheckEvent.addEventListener('recheck', recheck)
    return () => sessionRecheckEvent.removeEventListener('recheck', recheck)
  }, [])
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>
}
