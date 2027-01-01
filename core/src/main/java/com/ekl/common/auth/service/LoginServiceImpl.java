// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S068] 2026-12-20 세션 주기 재확인 제거, 계정 상태가 바뀔 때만 세션 정리
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S108] 2027-01-01 트랜잭션 없던 세션 메서드 5개도 Service 규칙대로 짧은 읽기 트랜잭션(세션 쓰기는 Redis에만)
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
    public SessionContext openSession(String sessionId, LoginIdentity identity) {
        return blo.openSession(sessionId, identity);
    }

    /** The context usually comes from Redis; a short read transaction like every Service read (owner's decision). */
    @Override
    @Transactional(readOnly = true)
    public SessionContext current(String sessionId, UUID accountId) {
        return blo.current(sessionId, accountId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AssignmentSummary> assignments(String sessionId, UUID accountId) {
        return blo.assignments(sessionId, accountId);
    }

    @Override
    @Transactional(readOnly = true)
    public SessionContext selectAssignment(String sessionId, UUID accountId, UUID assignmentId, long expectedRevision) {
        return blo.selectAssignment(sessionId, accountId, assignmentId, expectedRevision);
    }

    /** Called after the department change committed; reads the department's accounts, writes only to Redis. */
    @Override
    @Transactional(readOnly = true)
    public int recheckDepartment(UUID departmentId) {
        return blo.recheckDepartment(departmentId);
    }

    @Override
    @Transactional(readOnly = true)
    public int recheckAccounts(java.util.Collection<UUID> accountIds) {
        return blo.recheckAccounts(accountIds);
    }

    @Override
    @Transactional(readOnly = true)
    public int endSessions(java.util.Collection<UUID> accountIds) {
        return blo.endSessions(accountIds);
    }
}
