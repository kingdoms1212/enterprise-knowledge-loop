// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl.service;

import java.util.Collection;
import java.util.UUID;

/**
 * Lets other modules keep the search lookup tables current after they change resource dependencies. It joins the
 * caller's transaction and refuses to run without one, so the lookup rows commit with the change itself.
 */
public interface PolicyGraphService {
    void dependenciesChanged(Collection<UUID> resourceIds);
}
