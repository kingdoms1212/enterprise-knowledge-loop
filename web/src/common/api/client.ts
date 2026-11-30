// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S030] 2026-11-29 실제 Core 연동 점검에서 찾은 화면 문제 수정
// [S033] 2026-11-30 종결 이슈에서 지식으로 다시 남기기
const apiRoot = '/api/v1'

export class ApiError extends Error {
  constructor(public readonly status: number, public readonly code?: string) {
    super('Core API returned ' + status)
    this.name = 'ApiError'
  }
}

export const sessionRecheckEvent = new EventTarget()

export function isAuthenticationError(error: unknown): error is ApiError {
  return error instanceof ApiError && (error.status === 401 || error.status === 403)
}

export function apiErrorMessage(error: unknown, conflict = '다른 변경이 먼저 반영되었습니다. 새로 조회해 주세요.'): string {
  if (!(error instanceof ApiError)) return '서버에 연결할 수 없습니다. 연결을 확인하고 다시 시도해 주세요.'
  if (error.code === 'ASSIGNMENT_REQUIRED') return '업무 소속을 다시 선택해 주세요.'
  if (error.code === 'ASSIGNMENT_CHANGED') return '업무 소속이 바뀌었습니다. 해당 소속에서 다시 시도해 주세요.'
  if (error.code === 'LOGIN_LOCKED') return '로그인 실패가 반복되어 잠시 잠겼습니다. 몇 분 뒤 다시 시도해 주세요.'
  if (error.code === 'ORGANIZATION_BUSY') return '다른 변경을 처리하는 중입니다. 잠시 후 다시 시도해 주세요.'
  if (error.code === 'KNOWLEDGE_REJECTED') return '반려된 지식입니다. 이슈 화면에서 지식으로 남기기를 다시 요청한 뒤 올려 주세요.'
  if (error.code === 'DRAFT_PLACEHOLDER') return '[작성 필요]로 남은 적용 조건을 채운 뒤 올려 주세요.'
  switch (error.status) {
    case 401: return '로그인이 필요합니다. 다시 로그인해 주세요.'
    case 403: return '이 작업을 수행할 권한이 없습니다.'
    case 404: return '찾을 수 없음'
    case 409: return conflict
    case 413: return '파일 크기는 10 MiB 이하여야 합니다.'
    case 400:
    case 422: return '입력값을 확인하고 다시 시도해 주세요.'
    default: return '요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.'
  }
}

type RequestOptions = { method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'; body?: unknown; signal?: AbortSignal; idempotencyKey?: string }
type CsrfToken = { headerName: string; token: string }

let csrfInFlight: Promise<CsrfToken> | null = null

/** Parallel commands share one token request; the token itself is fetched per command burst, never cached. */
function csrfToken() {
  csrfInFlight ??= apiRequest<CsrfToken>('/authentication/csrf').finally(() => { csrfInFlight = null })
  return csrfInFlight
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, signal, idempotencyKey } = options
  const headers = new Headers({ Accept: 'application/json' })
  if (method !== 'GET') {
    const csrf = await csrfToken()
    headers.set(csrf.headerName, csrf.token)
  }
  if (idempotencyKey) headers.set('Idempotency-Key', idempotencyKey)
  if (body !== undefined && !(body instanceof FormData)) headers.set('Content-Type', 'application/json')

  const response = await fetch(apiRoot + path, {
    method,
    headers,
    credentials: 'same-origin',
    cache: 'no-store',
    signal,
    body: body instanceof FormData ? body : body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) {
    const problem = response.headers.get('content-type')?.includes('application/problem+json')
      ? await response.json().catch(() => null) : null
    const code = typeof problem?.code === 'string' ? problem.code : undefined
    if (path !== '/sessions' && path !== '/me'
        && (response.status === 401 || code === 'ASSIGNMENT_REQUIRED' || code === 'ASSIGNMENT_CHANGED')) {
      sessionRecheckEvent.dispatchEvent(new Event('recheck'))
    }
    throw new ApiError(response.status, code)
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}
