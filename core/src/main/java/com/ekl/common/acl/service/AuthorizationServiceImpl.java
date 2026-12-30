// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.common.acl.AccessDecision;
import com.ekl.common.acl.ResourceReadScope;
import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.acl.SearchFilter;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class AuthorizationServiceImpl implements AuthorizationService {
    private final AuthorizationBlo blo;

    AuthorizationServiceImpl(AuthorizationBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<UUID, ResourceReadScope> readableScopes(SessionContext session, List<UUID> ids, String type) {
        return blo.readableScopes(session, ids, type);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ResourceSearchScope> searchableScopes(SessionContext session, List<UUID> ids, String type) {
        return blo.searchableScopes(session, ids, type);
    }

    @Override
    @Transactional(readOnly = true)
    public SearchFilter searchFilter(SessionContext session) {
        return blo.searchFilter(session);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccessDecision checkRead(SessionContext session, UUID resourceId, String resourceType) {
        return blo.checkRead(session, resourceId, resourceType);
    }

    @Override
    @Transactional(readOnly = true)
    public AccessDecision check(SessionContext session, UUID resourceId, String resourceType, String action) {
        return blo.check(session, resourceId, resourceType, action);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean allowsTaskAccess(SessionContext session, UUID caseId, UUID taskId, String action) {
        return blo.allowsTaskAccess(session, caseId, taskId, action);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasRole(SessionContext session, String action, UUID departmentId) {
        return blo.hasRole(session, action, departmentId);
    }
}
