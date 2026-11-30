// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import type { ReactNode } from 'react'

/** Ledger table from the design sheet; rows become cards under 760px (components.css). */
export function Table<Row>({ label, rows, columns, rowKey, selected }: {
  label: string
  rows: readonly Row[]
  columns: readonly { key: string; heading: string; cell: (row: Row) => ReactNode }[]
  rowKey: (row: Row) => string
  selected?: (row: Row) => boolean
}) {
  return <div className="table-scroll"><table className="ledger-table">
    <caption className="sr-only">{label}</caption>
    <thead><tr>{columns.map((column) => <th key={column.key} scope="col">{column.heading}</th>)}</tr></thead>
    <tbody>{rows.map((row) => <tr key={rowKey(row)} className={selected?.(row) ? 'is-selected' : undefined}>
      {columns.map((column) => <td key={column.key}>{column.cell(row)}</td>)}
    </tr>)}</tbody>
  </table></div>
}
