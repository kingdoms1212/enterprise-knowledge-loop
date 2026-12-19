// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
package com.ekl.common.auth.service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public interface LoginService {
    LoginIdentity authenticate(UUID organizationId, String employeeNumber, String password);

    SessionContext openSession(String sessionId, LoginIdentity identity);

    SessionContext current(String sessionId, UUID accountId);

    default SessionContext current(RequestActor actor) {
        var current = current(actor.sessionId(), actor.accountId());
        var entry = actor.context();
        if (entry != null && (entry.contextRevision() != current.contextRevision()
                || !Objects.equals(entry.assignmentId(), current.assignmentId()))) {
            var failure = new ResponseStatusException(HttpStatus.CONFLICT);
            failure.getBody().setProperty("code", "ASSIGNMENT_CHANGED");
            throw failure;
        }
        return current;
    }

    List<AssignmentSummary> assignments(String sessionId, UUID accountId);

    SessionContext selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision);

    /** After Core changed a department: its people's sessions are checked against the database on their next request. */
    int recheckDepartment(UUID departmentId);
}
