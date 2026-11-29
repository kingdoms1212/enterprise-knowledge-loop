import { lazy, Suspense } from 'react'
import { BrowserRouter, Link, Navigate, Outlet, Route, Routes } from 'react-router-dom'
import { apiErrorMessage, isAuthenticationError } from '../../common/api/client'
import { Button } from '../../common/components/Button'
import { EmptyState, LoadingState, Notice } from '../../common/components/Feedback'
import { useSession } from '../../features/session/model/session'
import { AssignmentSelectionPage } from '../../pages/assignment-selection/AssignmentSelectionPage'
import { LoginPage } from '../../pages/login/LoginPage'
import { MainPage } from '../../pages/main/MainPage'
import { MyWorkPage } from '../../pages/my-work/MyWorkPage'
import { AppLayout } from '../layout/AppLayout'

const IssuesPage = lazy(() => import('../../pages/issues/IssuesPage').then((module) => ({ default: module.IssuesPage })))
const DocumentLibraryPage = lazy(() => import('../../pages/document-library/DocumentLibraryPage')
  .then((module) => ({ default: module.DocumentLibraryPage })))
const DocumentQueryPage = lazy(() => import('../../pages/document-query/DocumentQueryPage')
  .then((module) => ({ default: module.DocumentQueryPage })))
const KnowledgeWorkspacePage = lazy(() => import('../../pages/knowledge-workspace/KnowledgeWorkspacePage')
  .then((module) => ({ default: module.KnowledgeWorkspacePage })))
const DepartmentInboxPage = lazy(() => import('../../pages/department-inbox/DepartmentInboxPage')
  .then((module) => ({ default: module.DepartmentInboxPage })))
const OperationsPage = lazy(() => import('../../pages/operations/OperationsPage')
  .then((module) => ({ default: module.OperationsPage })))

const loading = <main className="auth-screen"><LoadingState label="화면 불러오는 중" /></main>

export function AppRouter() {
  return <BrowserRouter>
    <Suspense fallback={loading}><Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<RequireSession />}>
        <Route path="/assignments" element={<AssignmentSelectionPage />} />
        <Route element={<RequireAssignment />}>
          <Route element={<AppLayout />}>
            <Route index element={<MainPage />} />
            <Route path="/work" element={<MyWorkPage />} />
            <Route path="/issues" element={<IssuesPage />} />
            <Route path="/issues/:id" element={<IssuesPage />} />
            <Route path="/documents" element={<DocumentLibraryPage />} />
            <Route path="/query" element={<DocumentQueryPage />} />
            <Route path="/knowledge" element={<KnowledgeWorkspacePage />} />
            <Route path="/department-inbox" element={<DepartmentInboxPage />} />
            <Route path="/operations" element={<OperationsPage />} />
          </Route>
        </Route>
      </Route>
      <Route path="*" element={<main className="auth-screen">
        <EmptyState title="찾을 수 없음" description="주소를 확인해 주세요." action={<Link to="/" className="btn btn--secondary">업무 화면으로 이동</Link>} />
      </main>} />
    </Routes></Suspense>
  </BrowserRouter>
}

function RequireSession() {
  const session = useSession()
  if (session.isPending) return <main className="auth-screen"><LoadingState label="세션 확인 중" /></main>
  if (session.isError && !isAuthenticationError(session.error)) return <main className="auth-screen">
    <Notice tone="danger" announce>{apiErrorMessage(session.error)}</Notice><Button onClick={() => session.refetch()}>다시 확인</Button>
  </main>
  return session.isError || !session.data ? <Navigate replace to="/login" /> : <Outlet />
}

function RequireAssignment() {
  const session = useSession()
  return session.data?.assignmentId ? <Outlet /> : <Navigate replace to="/assignments" />
}
