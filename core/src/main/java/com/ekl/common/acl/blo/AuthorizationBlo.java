// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S107] 2027-01-01 framework ResourcePermissions 구현(기본 조회·쓰기 템플릿이 부름)
package com.ekl.common.acl.blo;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.common.acl.AccessDecision;
import com.ekl.common.acl.ResourceReadScope;
import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.acl.SearchFilter;
import com.ekl.framework.session.SessionContext;

public interface AuthorizationBlo extends com.ekl.framework.blo.ResourcePermissions {
    Map<UUID, ResourceReadScope> readableScopes(SessionContext session, List<UUID> resourceIds, String resourceType);
    List<ResourceSearchScope> searchableScopes(SessionContext session, List<UUID> resourceIds, String resourceType);
    /** Values for list and search SQL (ADR15); searchableScopes stays for checks of a few known resources. */
    SearchFilter searchFilter(SessionContext session);

    /** READ values for list SQL (BaseDao.findBySearch, readableBy): one query instead of a check per candidate. */
    com.ekl.common.acl.ReadFilter readFilter(SessionContext session);

    /** The same for another action (normal grants only), e.g. DOCUMENT_MANAGE on folders in a list. */
    com.ekl.common.acl.ReadFilter actionFilter(SessionContext session, String action);
    AccessDecision checkRead(SessionContext session, UUID resourceId, String resourceType);
    AccessDecision check(SessionContext session, UUID resourceId, String resourceType, String action);
    boolean allowsTaskAccess(SessionContext session, UUID caseId, UUID taskId, String action);
    boolean hasRole(SessionContext session, String action, UUID departmentId);
}
