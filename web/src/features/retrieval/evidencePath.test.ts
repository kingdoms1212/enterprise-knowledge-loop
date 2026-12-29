// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S080] 2026-12-30 근거 경로 한 줄
import { describe, expect, it } from 'vitest'
import { evidencePathText } from './evidencePath'

describe('evidencePathText', () => {
  it('names the seed, the concept and every relation in plain words', () => {
    expect(evidencePathText({ seedTitle: '결제 오류 기록', via: '결제 화면 E7731', relations: ['CAUSED_BY', 'RESOLVED_BY'],
      reached: 'PG 인증서 만료' })).toBe("'결제 오류 기록'에 나온 결제 화면 E7731 → 원인 → 조치 → PG 인증서 만료")
  })
  it('does not repeat a concept both sources name', () => {
    expect(evidencePathText({ seedTitle: '기록', via: '큐 정체', relations: [], reached: '큐 정체' })).toBe("'기록'에 나온 큐 정체")
  })
})
