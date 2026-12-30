// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S060] 2026-12-09 조직 승계가 acl DAO를 직접 부르던 부분을 acl 모듈 안으로 옮김 (모듈 경계)
package com.ekl.common.acl.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

/**
 * ACL changes another module makes as part of its own command (department succession). Every method joins the
 * caller's transaction and refuses to run without one, so the ACL change commits or rolls back with the command.
 */
public interface AccessHandOverService {
    /** The person behind an account, used for "the author may not approve" checks. */
    Optional<UUID> person(UUID organization, UUID account);

    boolean authorIsPerson(UUID author, UUID person);

    /**
     * Rules that name {@code from} now name {@code to} on every transferred resource; then the search indexes and
     * lookup tables are refreshed and resources left without a reader are recorded. {@code from} may be null when
     * the abolished department had no principal; only the refresh and the reader check run then.
     */
    void handOver(SessionContext session, UUID event, UUID from, UUID to, List<UUID> transferred);

    void audit(SessionContext session, UUID resource, String type, String action, String reason);
}
