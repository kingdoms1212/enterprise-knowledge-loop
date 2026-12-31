// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.common.auth.service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;

public interface LoginService {
    LoginIdentity authenticate(UUID organizationId, String employeeNumber, String password);

    SessionContext openSession(String sessionId, LoginIdentity identity);

    SessionContext current(String sessionId, UUID accountId);

    default SessionContext current(RequestActor actor) {
        var current = current(actor.sessionId(), actor.accountId());
        var entry = actor.context();
        if (entry != null && (entry.contextRevision() != current.contextRevision()
                || !Objects.equals(entry.assignmentId(), current.assignmentId()))) {
            var failure = new ConflictException();
            failure.code(ErrorCode.ASSIGNMENT_CHANGED);
            throw failure;
        }
        return current;
    }

    List<AssignmentSummary> assignments(String sessionId, UUID accountId);

    SessionContext selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision);

    /** After Core changed a department: its people's sessions are checked against the database on their next request. */
    int recheckDepartment(UUID departmentId);

    /**
     * Assignment or department changed for these accounts (daily HR sync, an admin change): their sessions are checked
     * against the database on the next request. Call after the change committed.
     */
    int recheckAccounts(java.util.Collection<UUID> accountIds);

    /**
     * The accounts left, were disabled or had their password or roles reset: every session of theirs ends now, on every
     * server. Call after the change committed (account disable, daily HR sync).
     */
    int endSessions(java.util.Collection<UUID> accountIds);
}
