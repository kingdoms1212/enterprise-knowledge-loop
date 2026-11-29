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
