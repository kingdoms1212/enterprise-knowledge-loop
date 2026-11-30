// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S026] 2026-11-29 최종 디자인 시안 기준으로 Web 재구성
import { Chip } from '../../../common/components/Feedback'

const parseStatuses = {
  PENDING: { label: '파싱 대기', tone: 'neutral' },
  PARSED: { label: '파싱 완료', tone: 'primary' },
  OCR_REQUIRED: { label: 'OCR 필요', tone: 'warning' },
  QUALITY_FAILED: { label: '품질 검토 필요', tone: 'warning' },
  FAILED: { label: '파싱 실패', tone: 'danger' },
} as const
const publishStatuses = {
  DRAFT: { label: '미게시', tone: 'neutral' },
  PUBLISHED: { label: '게시', tone: 'success' },
  RETIRED: { label: '게시 회수 (근거 제외)', tone: 'neutral' },
} as const

export function ParseStatus({ status }: { status: string | null }) {
  const state = status ? parseStatuses[status as keyof typeof parseStatuses] : undefined
  return <Chip tone={state?.tone ?? 'neutral'}>{state?.label ?? '처리 상태 없음'}</Chip>
}

export function PublishStatus({ status }: { status: string }) {
  const state = publishStatuses[status as keyof typeof publishStatuses]
  return <Chip tone={state?.tone ?? 'neutral'}>{state?.label ?? '게시 상태 없음'}</Chip>
}
