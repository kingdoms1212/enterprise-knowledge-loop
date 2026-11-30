// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import type { ButtonHTMLAttributes } from 'react'

export type ButtonVariant = 'primary' | 'secondary' | 'ai' | 'danger' | 'danger-solid' | 'ghost' | 'link'

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: ButtonVariant
  size?: 'sm'
  busy?: boolean
  busyLabel?: string
}

/** Design system button (final-ekl components.css `.btn`). One primary per screen. */
export function Button({
  variant = 'secondary', size, type = 'button', busy = false, busyLabel = '처리 중…',
  disabled, children, className = '', ...props
}: ButtonProps) {
  const classes = ['btn', 'btn--' + variant, size ? 'btn--' + size : '', className].filter(Boolean).join(' ')
  return (
    <button {...props} type={type} disabled={disabled || busy} aria-busy={busy || undefined} className={classes}>
      {busy ? busyLabel : children}
    </button>
  )
}

export function buttonClass(variant: ButtonVariant = 'secondary', size?: 'sm') {
  return ['btn', 'btn--' + variant, size ? 'btn--' + size : ''].filter(Boolean).join(' ')
}
