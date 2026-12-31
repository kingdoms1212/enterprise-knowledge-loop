// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.session;

import java.util.UUID;

import com.ekl.framework.exception.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;

public record RequestActor(String sessionId, UUID accountId, SessionContext context) {
    public RequestActor(String sessionId, UUID accountId) {
        this(sessionId, accountId, null);
    }

    public static RequestActor from(HttpServletRequest request, Authentication authentication) {
        if (request.getAttribute(RequestActor.class.getName()) instanceof RequestActor actor) {
            return actor;
        }
        var session = request.getSession(false);
        if (session == null || authentication == null || !authentication.isAuthenticated()) {
            throw new UnauthorizedException();
        }
        try {
            return new RequestActor(session.getId(), UUID.fromString(authentication.getName()));
        } catch (IllegalArgumentException failure) {
            throw new UnauthorizedException();
        }
    }
}
