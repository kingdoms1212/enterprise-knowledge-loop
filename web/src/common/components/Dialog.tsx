// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useEffect, useId, useRef } from 'react'
import type { ReactNode } from 'react'

/** Native modal dialog styled like the design sheet's dialog (head · body). Focus returns to the trigger on close. */
export function Dialog({ open, title, onClose, children, badge }: {
  open: boolean; title: string; onClose: () => void; children: ReactNode; badge?: ReactNode
}) {
  const element = useRef<HTMLDialogElement>(null)
  const titleId = useId()
  useEffect(() => {
    const dialog = element.current
    if (!open || !dialog || dialog.open) return
    const trigger = document.activeElement
    dialog.showModal()
    return () => {
      if (dialog.open) dialog.close()
      if (trigger instanceof HTMLElement && trigger.isConnected) trigger.focus()
    }
  }, [open])
  return (
    <dialog ref={element} aria-labelledby={titleId} className="ekl-modal"
      onCancel={(event) => { event.preventDefault(); onClose() }}>
      <div className="dialog-preview__head">
        <strong id={titleId}>{title}</strong>
        <span className="row-inline">{badge}
          <button type="button" className="btn btn--ghost btn--sm" aria-label="닫기" onClick={onClose}>×</button>
        </span>
      </div>
      <div className="dialog-preview__body">{open ? children : null}</div>
    </dialog>
  )
}
