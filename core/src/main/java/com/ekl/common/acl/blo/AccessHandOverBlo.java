// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S060] 2026-12-09 조직 승계가 acl DAO를 직접 부르던 부분을 acl 모듈 안으로 옮김 (모듈 경계)
package com.ekl.common.acl.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

public interface AccessHandOverBlo {
    Optional<UUID> person(UUID organization, UUID account);

    boolean authorIsPerson(UUID author, UUID person);

    void handOver(SessionContext session, UUID event, UUID from, UUID to, List<UUID> transferred);

    void audit(SessionContext session, UUID resource, String type, String action, String reason);
}
