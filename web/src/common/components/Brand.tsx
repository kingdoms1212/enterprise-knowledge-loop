// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { Link } from 'react-router-dom'

/** Rail brand from the final design: mark, name and the "내부 AI" badge. */
export function Brand() {
  return <div className="rail-brand">
    <Link to="/" className="rail-brand__left">
      <span className="rail-brand__mark" aria-hidden="true">E</span>
      <span className="rail-brand__name">EKL</span>
    </Link>
    <span className="rail-ai-badge"><span className="rail-ai-dot" aria-hidden="true" />내부 AI</span>
  </div>
}
