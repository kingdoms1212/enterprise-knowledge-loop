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
