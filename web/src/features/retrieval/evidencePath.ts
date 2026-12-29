// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S080] 2026-12-30 GraphRAG 근거 경로를 사람이 읽는 한 줄로(질의 화면·검색 추적 화면 공용)

const RELATION_WORDS: Record<string, string> = { CAUSED_BY: '원인', RESOLVED_BY: '조치', AFFECTS: '영향' }

export type EvidencePathParts = { seedTitle: string; via: string; relations: string[]; reached: string | null }

/** "'결제 오류 기록'에 나온 결제 화면 E7731 → 원인 → 조치 → PG 인증서 만료" */
export function evidencePathText(path: EvidencePathParts): string {
  const steps = [path.via, ...path.relations.map((type) => RELATION_WORDS[type] ?? type)]
  if (path.reached && path.reached !== path.via) steps.push(path.reached)
  return `'${path.seedTitle}'에 나온 ${steps.join(' → ')}`
}
