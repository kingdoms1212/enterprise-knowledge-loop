// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
package com.ekl.common.support.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;

public interface CommandDao {
    void lockOrganization(UUID organization);
    void lockOrganizationForQuery(UUID organization);
    void lockWork(UUID organization);
    void bumpPolicyEpoch(UUID organization);
    boolean claim(SessionContext session, String operation, String key, byte[] hash);
    CommandResult replay(SessionContext session, String operation, String key, byte[] hash);
    void complete(SessionContext session, String operation, String key, int status, CommandResult result);

    Optional<Integer> findMatchingResponseStatus(UUID actorId, String operation, String key, byte[] requestHash);
}
