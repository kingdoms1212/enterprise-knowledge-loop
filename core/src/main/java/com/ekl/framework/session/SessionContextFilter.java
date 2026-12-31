// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.session;

import java.io.IOException;
import java.util.Set;

import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.exception.UnauthorizedException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public final class SessionContextFilter extends OncePerRequestFilter {
    private static final Set<String> PUBLIC = Set.of(
            "GET /api/v1/authentication/csrf", "GET /api/v1/authentication/providers", "POST /api/v1/sessions");
    private static final Set<String> WITHOUT_ASSIGNMENT = Set.of(
            "GET /api/v1/me", "GET /api/v1/me/assignments", "PUT /api/v1/sessions/current/assignment");
    private final CurrentSession sessions;

    public SessionContextFilter(CurrentSession sessions) {
        this.sessions = sessions;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        var path = request.getServletPath();
        var route = request.getMethod() + " " + path;
        return !path.startsWith("/api/v1/") || PUBLIC.contains(route) || "DELETE /api/v1/sessions/current".equals(route);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        RequestActor actor;
        try {
            var principal = RequestActor.from(request, SecurityContextHolder.getContext().getAuthentication());
            actor = new RequestActor(principal.sessionId(), principal.accountId(),
                    sessions.current(principal.sessionId(), principal.accountId()));
        } catch (UnauthorizedException failure) {
            unauthorized(response);
            return;
        }
        if (actor.context().assignmentId() == null
                && !WITHOUT_ASSIGNMENT.contains(request.getMethod() + " " + request.getServletPath())) {
            forbidden(response, ErrorCode.ASSIGNMENT_REQUIRED.name());
            return;
        }
        request.setAttribute(RequestActor.class.getName(), actor);
        chain.doFilter(request, response);
    }

    public static void unauthorized(HttpServletResponse response) throws IOException {
        problem(response, HttpStatus.UNAUTHORIZED, ErrorCode.SESSION_REQUIRED.name());
    }

    public static void forbidden(HttpServletResponse response, String code) throws IOException {
        problem(response, HttpStatus.FORBIDDEN, code);
    }

    private static void problem(HttpServletResponse response, HttpStatus status, String code) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/problem+json");
        response.getWriter().write("{\"status\":" + status.value() + ",\"code\":\"" + code + "\"}");
    }
}
