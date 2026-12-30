// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
package com.ekl.common.support.service;

import java.util.UUID;
import java.util.function.Supplier;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;

public interface CommandService {
    void lockOrganization(UUID organization);
    void lockOrganizationForQuery(UUID organization);

    /**
     * Serializes organization business writes that do not change who can search or read what. It does not wait for
     * in-flight RAG queries. Commands that change search eligibility use {@link #lockOrganization(UUID)}.
     */
    void lockWork(UUID organization);
    void bumpPolicyEpoch(UUID organization);
    UUID enqueue(String aggregateType, UUID aggregateId, long revision, String event, UUID actor, UUID version);
    CommandResult once(SessionContext session, String operation, String key, byte[] hash,
                       int status, Supplier<CommandResult> command);
}
