// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
package com.ekl.common.auth.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.session.SessionContext;

public interface LoginBlo {
    Optional<LoginIdentity> authenticate(UUID organizationId, String employeeNumber, String password);

    SessionContext openSession(String sessionId, LoginIdentity identity);

    SessionContext current(String sessionId, UUID accountId);

    List<AssignmentSummary> assignments(String sessionId, UUID accountId);

    SessionContext selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision);

    /** Marks the sessions of everyone assigned to the department for a database check on their next request. */
    int recheckDepartment(UUID departmentId);

    int recheckAccounts(java.util.Collection<UUID> accountIds);

    int endSessions(java.util.Collection<UUID> accountIds);
}
