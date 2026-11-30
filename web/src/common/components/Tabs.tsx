// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { useId, useRef } from 'react'
import type { ReactNode } from 'react'

/** Stream tabs (design `.stream-tabs`) with arrow-key navigation. */
export function Tabs({ label, tabs, selected, onSelect }: {
  label: string
  tabs: readonly { id: string; label: string; content: ReactNode }[]
  selected: string
  onSelect: (id: string) => void
}) {
  const prefix = useId()
  const buttons = useRef<(HTMLButtonElement | null)[]>([])
  return <>
    <div role="tablist" aria-label={label} className="stream-tabs">
      {tabs.map((item, index) => <button key={item.id} id={prefix + '-tab-' + item.id}
        ref={(element) => { buttons.current[index] = element }} type="button" role="tab"
        aria-selected={item.id === selected} aria-controls={prefix + '-panel-' + item.id}
        tabIndex={item.id === selected ? 0 : -1} className={'stream-tab' + (item.id === selected ? ' is-active' : '')}
        onClick={() => onSelect(item.id)}
        onKeyDown={(event) => {
          const next = event.key === 'ArrowRight' ? (index + 1) % tabs.length
            : event.key === 'ArrowLeft' ? (index + tabs.length - 1) % tabs.length
            : event.key === 'Home' ? 0 : event.key === 'End' ? tabs.length - 1 : undefined
          if (next === undefined) return
          event.preventDefault()
          onSelect(tabs[next].id)
          buttons.current[next]?.focus()
        }}>{item.label}</button>)}
    </div>
    {tabs.map((tab) => <div key={tab.id} id={prefix + '-panel-' + tab.id} role="tabpanel"
      hidden={tab.id !== selected} tabIndex={tab.id === selected ? 0 : -1}
      aria-labelledby={prefix + '-tab-' + tab.id} className="stack">{tab.content}</div>)}
  </>
}
