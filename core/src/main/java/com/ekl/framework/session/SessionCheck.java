// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 권한 재확인 때 쓰는 '지금 세션': Service가 만들어 BLO에 넘김(BLO는 세션을 직접 찾지 않음)
package com.ekl.framework.session;

/**
 * The session as it is right now, read again when a phase checks permissions a second time (a question's search,
 * selection and finish). The Service builds it at its entrance; the BLO only calls it at the moment it re-checks, so
 * the session is read as often and at the same points as before.
 */
@FunctionalInterface
public interface SessionCheck {
    SessionContext current();
}
