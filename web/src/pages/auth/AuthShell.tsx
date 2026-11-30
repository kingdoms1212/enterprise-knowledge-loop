// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import type { ReactNode } from 'react'

/** Login and assignment layout of design 01: dark identity pane and the form card. */
export function AuthShell({ title, step, children }: { title: string; step: 'login' | 'assign'; children: ReactNode }) {
  return <div className="auth-shell">
    <aside className="auth-brand-pane" aria-label="시스템 소개">
      <div className="stack">
        <div className="row-inline">
          <span className="rail-brand__mark" aria-hidden="true">E</span>
          <span className="rail-brand__name">EKL</span>
          <span className="rail-ai-badge"><span className="rail-ai-dot" aria-hidden="true" />내부 AI</span>
        </div>
        <p className="page-h1 auth-brand-pane__title">권한 범위 안에서 일하는<br />사내 문서·VOC 지식 시스템</p>
        <p className="auth-brand-pane__desc">선택한 업무 소속(본직·겸직)에 따라 볼 수 있는 문서, VOC 이슈, AI 질의 근거, 승인 메뉴가
          바뀝니다. 외부 AI 서비스로 사내 자료가 전송되지 않습니다.</p>
      </div>
      <div className="dept-card">
        <span className="dept-card__label">보안 · 권한 기준</span>
        <span className="dept-card__value">사전 권한 필터 적용 · 권한 없는 자료 비노출</span>
      </div>
    </aside>
    <main className="auth-form-pane">
      <section className="auth-card" aria-labelledby="auth-heading">
        <div className="row-between">
          <h1 id="auth-heading" className="page-h1">{title}</h1>
          <div className="seg-filters" aria-label="인증 단계">
            <span className={'seg-btn' + (step === 'login' ? ' is-active' : '')} aria-current={step === 'login' ? 'step' : undefined}>로그인</span>
            <span className={'seg-btn' + (step === 'assign' ? ' is-active' : '')} aria-current={step === 'assign' ? 'step' : undefined}>업무 소속 선택</span>
          </div>
        </div>
        {children}
      </section>
    </main>
  </div>
}
