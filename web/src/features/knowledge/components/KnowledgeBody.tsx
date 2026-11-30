// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S030] 2026-11-29 실제 Core 연동 점검에서 찾은 화면 문제 수정
import type { ReactNode } from 'react'

/**
 * Read view of a knowledge body. Drafts are plain text with a few markdown marks ("## 제목", "- 항목", "1. 단계");
 * only those are drawn, everything else stays as text (no HTML is interpreted).
 */
export function KnowledgeBody({ text }: { text: string }) {
  const blocks: ReactNode[] = []
  let list: { ordered: boolean; items: string[] } | null = null
  const flush = () => {
    if (!list) return
    const items = list.items.map((item, index) => <li key={index}>{item}</li>)
    blocks.push(list.ordered ? <ol key={blocks.length} className="knowledge-body__list">{items}</ol>
      : <ul key={blocks.length} className="knowledge-body__list">{items}</ul>)
    list = null
  }
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim()
    const heading = /^#{1,6}\s+(.*)$/.exec(line)
    const bullet = /^[-*]\s+(.*)$/.exec(line)
    const step = /^\d+[.)]\s+(.*)$/.exec(line)
    if (bullet || step) {
      const ordered = Boolean(step)
      if (list && list.ordered !== ordered) flush()
      list ??= { ordered, items: [] }
      list.items.push((bullet ?? step)![1])
      continue
    }
    flush()
    if (!line) continue
    blocks.push(heading ? <strong key={blocks.length} className="knowledge-body__heading">{heading[1]}</strong>
      : <p key={blocks.length} className="refined-voc__body">{line}</p>)
  }
  flush()
  return <div className="knowledge-body">{blocks}</div>
}
