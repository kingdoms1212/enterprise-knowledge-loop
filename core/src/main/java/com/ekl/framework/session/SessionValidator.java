// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 세션 뼈대를 framework/session으로 옮김 (로그인 업무는 common/auth에 남김)
package com.ekl.framework.session;

import java.util.Optional;
import java.util.UUID;

/**
 * Asks the business database whether a stored session context is still valid (account active, version unchanged,
 * assignment still held). Implemented by the login module; the framework only knows when to ask.
 */
public interface SessionValidator {
    Optional<SessionContext> validContext(UUID accountId, UUID employmentId, long authVersion, UUID assignmentId);
}
