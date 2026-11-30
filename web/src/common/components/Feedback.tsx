// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import type { ReactNode } from 'react'

export type ChipTone = 'neutral' | 'primary' | 'success' | 'warning' | 'danger' | 'ai' | 'scope' | 'security'
  | 'dup' | 'rel' | 'pre' | 'cause' | 'demo'
type Tone = 'neutral' | 'info' | 'success' | 'warning' | 'danger' | 'ai'

const chipFor: Record<Tone, ChipTone> = {
  neutral: 'neutral', info: 'primary', success: 'success', warning: 'warning', danger: 'danger', ai: 'ai',
}

/** Status chip. Status is never color only: the label is always text. */
export function Chip({ tone = 'neutral', children }: { tone?: ChipTone; children: ReactNode }) {
  return <span className={'chip chip--' + tone}>{children}</span>
}

export function Badge({ tone = 'neutral', children }: { tone?: Tone; children: ReactNode }) {
  return <Chip tone={chipFor[tone]}>{children}</Chip>
}

export function Notice({ tone = 'info', title, children, announce = false, action }: {
  tone?: Tone; title?: string; children: ReactNode; announce?: boolean; action?: ReactNode
}) {
  const kind = tone === 'success' ? 'success' : tone === 'warning' ? 'warning' : tone === 'danger' ? 'danger' : 'neutral'
  return (
    <div className={'callout callout--' + kind} role={announce ? (tone === 'danger' ? 'alert' : 'status') : undefined}>
      <span>{title && <strong>{title} </strong>}{children}</span>
      {action}
    </div>
  )
}

export function EmptyState({ title, description, action }: { title: string; description: string; action?: ReactNode }) {
  return <div className="empty-state">
    <strong className="empty-state__title">{title}</strong>
    <p className="empty-state__desc">{description}</p>
    {action}
  </div>
}

export function LoadingState({ label }: { label: string }) {
  return <div className="skeleton-box" role="status" aria-label={label}>
    <div className="skeleton-line" style={{ width: '45%' }} />
    <div className="skeleton-line" style={{ width: '85%' }} />
    <div className="skeleton-line" style={{ width: '65%' }} />
  </div>
}
