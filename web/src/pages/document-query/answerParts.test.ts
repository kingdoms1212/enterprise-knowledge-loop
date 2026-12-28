// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 답변 속 내부 링크만 화면 링크로
import { describe, expect, it } from 'vitest'
import { answerParts } from './DocumentQueryPage'

const ID = '0b9f3c1e-8a2d-4c55-9e10-3f6a7b8c9d01'

describe('answerParts', () => {
  it('turns only internal detail links into links', () => {
    expect(answerParts(`규정은 [휴가 규정](/documents?document=${ID})을 보세요 [1]. [밖](https://evil.example)`)).toEqual([
      '규정은 ', { text: '휴가 규정', to: `/documents?document=${ID}` }, '을 보세요 [1]. [밖](https://evil.example)'])
  })
  it('leaves images and other paths as text', () => {
    expect(answerParts(`![x](/documents?document=${ID}) [y](/operations)`)).toEqual([
      `![x](/documents?document=${ID}) [y](/operations)`])
  })
})
