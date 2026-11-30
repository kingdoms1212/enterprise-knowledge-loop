// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
export type CursorPage<T> = { items: T[]; nextCursor: string | null }

export function cursorPath(path: string, cursor: string | null) {
  return cursor ? path + '?cursor=' + encodeURIComponent(cursor) : path
}
