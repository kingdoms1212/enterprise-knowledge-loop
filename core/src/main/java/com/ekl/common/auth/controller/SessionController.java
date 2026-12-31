// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S032] 2026-11-30 권한 선언 자동 시험과 리뷰 P3 결함 수정
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 영역 DTO를 주고받고 변환은 Converter에서만
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.common.auth.controller;

import com.ekl.framework.exception.UnauthorizedException;
import com.ekl.framework.web.Convert;
import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.common.auth.service.LoginService;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class SessionController {
    private final LoginService service;
    private final SecurityContextRepository securityContexts;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

    SessionController(LoginService service, SecurityContextRepository securityContexts) {
        this.service = service;
        this.securityContexts = securityContexts;
        this.logoutHandler.setSecurityContextRepository(securityContexts);
    }

    @GetMapping("/authentication/providers")
    @PreAuthorize("permitAll()")
    List<Provider> providers() {
        return List.of(new Provider("LOCAL"));
    }

    @GetMapping("/authentication/csrf")
    @PreAuthorize("permitAll()")
    CsrfToken csrf(CsrfToken token) {
        return token;
    }

    @PostMapping("/sessions")
    @PreAuthorize("permitAll()")
    SessionContextResponse login(@RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        var identity = service.authenticate(body.organizationId(), body.employeeNumber(), body.password());
        var previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        var session = request.getSession(true);
        try {
            var context = service.openSession(session.getId(), identity);
            var security = SecurityContextHolder.createEmptyContext();
            security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    identity.accountId().toString(), null, List.of()));
            securityContexts.saveContext(security, request, response);
            SecurityContextHolder.setContext(security);
            return AuthConverter.response(context);
        } catch (RuntimeException failure) {
            session.invalidate();
            throw failure;
        }
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    SessionContextResponse me(HttpServletRequest request, Authentication authentication) {
        var actor = RequestActor.from(request, authentication);
        return AuthConverter.response(actor.context() == null ? service.current(actor.sessionId(), actor.accountId()) : actor.context());
    }

    @GetMapping("/me/assignments")
    @PreAuthorize("isAuthenticated()")
    List<AssignmentSummaryResponse> assignments(HttpServletRequest request, Authentication authentication) {
        return Convert.list(service.assignments(sessionId(request), accountId(authentication)), AuthConverter::response);
    }

    @PutMapping("/sessions/current/assignment")
    @PreAuthorize("isAuthenticated()")
    SessionContextResponse selectAssignment(@RequestBody AssignmentRequest body, HttpServletRequest request,
                                    Authentication authentication) {
        return AuthConverter.response(service.selectAssignment(sessionId(request), accountId(authentication),
                body.assignmentId(), body.expectedRevision()));
    }

    @DeleteMapping("/sessions/current")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        logoutHandler.logout(request, response, authentication);
    }

    private static String sessionId(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session == null) {
            throw new UnauthorizedException();
        }
        return session.getId();
    }

    private static UUID accountId(Authentication authentication) {
        return UUID.fromString(authentication.getName());
    }

    record Provider(String code) {
    }

    record LoginRequest(@JsonProperty("organization_id") UUID organizationId,
                        @JsonProperty("employee_number") String employeeNumber, String password) {
    }

    record AssignmentRequest(@JsonProperty("assignment_id") UUID assignmentId,
                             @JsonProperty("expected_revision") long expectedRevision) {
    }
}
