// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 읽는 사람 없는 자료 점검에 쓰는 조회(문서·조직·읽을 수 있는 사람)
package com.ekl.common.acl.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

/** Reads of the no-reader check: organizations, documents in force and who could read them. */
public interface NoReaderQueryDao {

    List<UUID> organizations();

    /** Documents still in force (not disposed, not deliberately blocked). */
    List<UUID> documents(UUID organization);

    Optional<Integer> classification(UUID organization, UUID resource);

    /** Active account·employment·assignment triples that hold READ through a role and enough clearance. */
    List<SessionContext> candidateReaders(UUID organization, int classification);

    boolean disposed(UUID resource);

    Optional<String> title(UUID resource);
}
