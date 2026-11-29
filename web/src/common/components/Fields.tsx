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
