// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.common.auth.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.UnauthorizedException;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.blo.LoginBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class LoginServiceImpl implements LoginService {
    private final LoginBlo blo;

    LoginServiceImpl(LoginBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(noRollbackFor = BusinessException.class)
    public LoginIdentity authenticate(UUID organizationId, String employeeNumber, String password) {
        return blo.authenticate(organizationId, employeeNumber, password)
                .orElseThrow(() -> new UnauthorizedException());
    }

    @Override
    @Transactional
    public SessionContext openSession(String sessionId, LoginIdentity identity) {
        return blo.openSession(sessionId, identity);
    }

    /** No transaction of its own: the context usually comes from Redis and must not take a database connection. */
    @Override
    public SessionContext current(String sessionId, UUID accountId) {
        return blo.current(sessionId, accountId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AssignmentSummary> assignments(String sessionId, UUID accountId) {
        return blo.assignments(sessionId, accountId);
    }

    @Override
    public SessionContext selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision) {
        return blo.selectAssignment(sessionId, accountId, assignmentId, expectedRevision);
    }

    /** Called after the department change committed, so no transaction of its own. */
    @Override
    public int recheckDepartment(UUID departmentId) {
        return blo.recheckDepartment(departmentId);
    }

    @Override
    public int recheckAccounts(java.util.Collection<UUID> accountIds) {
        return blo.recheckAccounts(accountIds);
    }

    @Override
    public int endSessions(java.util.Collection<UUID> accountIds) {
        return blo.endSessions(accountIds);
    }
}
