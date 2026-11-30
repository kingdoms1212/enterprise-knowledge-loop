// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { BookMarked, CircleCheckBig, Clock3, FolderClosed, Gauge, House, Inbox, LayoutGrid, Search } from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { apiErrorMessage } from '../../common/api/client'
import { Brand } from '../../common/components/Brand'
import { Button } from '../../common/components/Button'
import { Notice } from '../../common/components/Feedback'
import { useOperationsCapabilities } from '../../features/operations/model/operations'
import { useAssignments, useSession, useSessionActions } from '../../features/session/model/session'
import type { Session } from '../../features/session/api/sessionApi'
import { useWorkTabs } from '../../features/work-tabs/model/workTabs'

type NavItem = { path: string | null; label: string; icon: LucideIcon; end?: boolean }

const navigation: { title: string; items: NavItem[] }[] = [
  { title: '업무', items: [
    { path: '/', label: '업무 현황', icon: House, end: true },
    { path: '/work', label: '내 업무', icon: LayoutGrid },
    { path: '/issues', label: 'VOC 이슈', icon: Clock3 },
  ] },
  { title: '지식', items: [
    { path: '/query', label: '문서·지식 질의', icon: Search },
    { path: '/documents', label: '문서함', icon: FolderClosed },
    { path: '/knowledge', label: '지식 승인', icon: CircleCheckBig },
    { path: '/department-inbox', label: '부서 지식함', icon: Inbox },
    { path: null, label: '지식·문서 자산', icon: BookMarked },
  ] },
]

const pageTabs: Record<string, string> = {
  '/': '업무 현황', '/work': '내 업무', '/issues': 'VOC 이슈', '/query': '문서·지식 질의', '/documents': '문서함',
  '/knowledge': '지식 승인', '/department-inbox': '부서 지식함', '/operations': '운영 관리',
}

export function AppLayout() {
  const { data: session } = useSession()
  if (!session?.assignmentId) return null
  const key = [session.accountId, session.assignmentId, session.contextRevision].join(':')
  return <Workspace key={key} session={session} />
}

function Workspace({ session }: { session: Session }) {
  const navigate = useNavigate()
  const location = useLocation()
  const tabs = useWorkTabs((state) => state.tabs)
  const actions = useSessionActions()
  const assignments = useAssignments(session)
  const canOperate = useOperationsCapabilities(session).data?.operations
  const current = assignments.data?.find(({ id }) => id === session.assignmentId)
  const [error, setError] = useState('')
  const [switching, setSwitching] = useState(false)

  useEffect(() => {
    const label = pageTabs[location.pathname]
    if (label) useWorkTabs.getState().open({ path: location.pathname, label })
  }, [location.pathname])

  async function logout() {
    setError('')
    try {
      await actions.logout()
      navigate('/login', { replace: true })
    } catch (failure) {
      setError(apiErrorMessage(failure))
    }
  }

  async function switchAssignment(id: string) {
    if (id === session.assignmentId) return
    setSwitching(true)
    setError('')
    // Leave the current screen first: it belongs to the old assignment and must not reopen as a tab afterwards.
    navigate('/', { replace: true })
    try {
      await actions.selectAssignment(id, session)
    } catch (failure) {
      setError(apiErrorMessage(failure))
    } finally {
      setSwitching(false)
    }
  }

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const question = String(new FormData(event.currentTarget).get('q') ?? '').trim()
    navigate(question ? '/query?q=' + encodeURIComponent(question) : '/query')
  }

  function closeTab(path: string) {
    useWorkTabs.getState().close(path)
    if (location.pathname + location.search === path || location.pathname === path) {
      navigate(useWorkTabs.getState().tabs.at(-1)?.path ?? '/')
    }
  }

  const currentPath = location.pathname + location.search
  return <div className="studio-shell">
    <a href="#main-content" className="skip-link">본문으로 건너뛰기</a>
    <aside className="studio-rail" aria-label="주 메뉴">
      <Brand />
      <nav className="rail-nav">
        {navigation.map(({ title, items }) => <div className="rail-section" key={title}>
          <p className="rail-section__label">{title}</p>
          {items.map(({ path, label, icon: Icon, end }) => path
            ? <NavLink key={label} to={path} end={end}
              className={({ isActive }) => 'rail-item' + (isActive ? ' is-active' : '')}>
              <Icon size={16} aria-hidden="true" /><span>{label}</span>
            </NavLink>
            : <span key={label} className="rail-item" aria-disabled="true" title="준비 중">
              <Icon size={16} aria-hidden="true" /><span>{label}</span>
            </span>)}
        </div>)}
        {canOperate && <div className="rail-section">
          <p className="rail-section__label">운영</p>
          <NavLink to="/operations" className={({ isActive }) => 'rail-item' + (isActive ? ' is-active' : '')}>
            <Gauge size={16} aria-hidden="true" /><span>운영 관리</span>
          </NavLink>
        </div>}
      </nav>
      <div className="rail-bottom">
        <div className="dept-card">
          <span className="dept-card__label">현재 업무 소속</span>
          <span className="dept-card__value">{current ? current.departmentName : '확인 중'}</span>
        </div>
      </div>
    </aside>
    <div className="studio-main-col">
      <header className="studio-header">
        <nav className="header-tabs" aria-label="열린 작업 탭">
          {tabs.map((tab) => {
            const active = tab.path === currentPath || tab.path === location.pathname
            return <span key={tab.path} className={'header-tab' + (active ? ' is-active' : '')}>
              <NavLink to={tab.path} end aria-current={active ? 'page' : undefined}>
                {tab.code && <span className="code-id">{tab.code}</span>} <span>{tab.label}</span>
              </NavLink>
              {tab.path !== '/' && <button type="button" className="header-tab__close" aria-label={tab.label + ' 탭 닫기'}
                onClick={() => closeTab(tab.path)}>×</button>}
            </span>
          })}
        </nav>
        <div className="header-controls">
          <form role="search" onSubmit={search}>
            <label className="search-box">
              <span className="sr-only">빠른 지식 검색</span>
              <Search size={14} aria-hidden="true" />
              <input type="search" name="q" placeholder="빠른 지식·이슈 검색" />
            </label>
          </form>
          <label htmlFor="header-assignment" className="sr-only">업무 소속 선택</label>
          <select id="header-assignment" className="dept-select" value={session.assignmentId ?? ''} disabled={switching}
            onChange={(event) => void switchAssignment(event.target.value)}>
            {(assignments.data ?? []).map((assignment) => <option key={assignment.id} value={assignment.id}>
              {assignment.departmentName} ({assignment.assignmentType === 'PRIMARY' ? '본직' : '겸직'})
            </option>)}
          </select>
          <div className="profile-pill">
            <span className="profile-pill__avatar" aria-hidden="true">{session.displayName.trim().charAt(0)}</span>
            <span>{session.displayName}</span>
          </div>
          <Button variant="ghost" size="sm" onClick={() => void logout()}>로그아웃</Button>
        </div>
      </header>
      <div id="main-content" tabIndex={-1}>
        {error && <div className="studio-canvas"><Notice tone="danger" announce>{error}</Notice></div>}
        <Outlet />
      </div>
    </div>
  </div>
}
