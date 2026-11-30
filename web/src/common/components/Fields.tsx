// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import type { InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react'

type FieldControl = { id: string; 'aria-invalid'?: true; 'aria-describedby'?: string }

export function FormField({ id, label, required, hint, error, children }: {
  id: string
  label: string
  required?: boolean
  hint?: string
  error?: string
  children: (control: FieldControl) => ReactNode
}) {
  const describedBy = [hint && id + '-hint', error && id + '-error'].filter(Boolean).join(' ')
  return (
    <div className="field-group">
      <label htmlFor={id} className="field-label">
        {label}{required && <span aria-hidden="true" className="field-req">*</span>}
      </label>
      {children({ id, 'aria-invalid': error ? true : undefined, 'aria-describedby': describedBy || undefined })}
      {hint && <span className="card__meta" id={id + '-hint'}>{hint}</span>}
      {error && <span role="alert" className="field-error" id={id + '-error'}>{error}</span>}
    </div>
  )
}

export function TextInput({ className = '', ...props }: InputHTMLAttributes<HTMLInputElement>) {
  return <input {...props} className={['text-input', props['aria-invalid'] ? 'is-error' : '', className].join(' ')} />
}

export function Select({ className = '', ...props }: SelectHTMLAttributes<HTMLSelectElement>) {
  return <select {...props} className={['select-input', className].join(' ')} />
}

export function Textarea({ className = '', ...props }: TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return <textarea {...props} className={['textarea-input', props['aria-invalid'] ? 'is-error' : '', className].join(' ')} />
}

export function Checkbox({ label, ...props }: Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> & { label: string }) {
  return <label className="check-label"><input {...props} type="checkbox" /><span>{label}</span></label>
}
