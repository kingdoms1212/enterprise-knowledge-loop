// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S037] 2026-11-30 허용 범위 일괄 계산
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

public interface AuthorizationDao {
    Optional<Subject> loadSubject(SessionContext session);

    List<UUID> loadPrincipals(SessionContext session, Subject subject);

    List<String> loadActions(UUID assignmentId);

    List<DimensionValue> loadSubjectScopes(SessionContext session);

    Optional<Policy> loadPolicy(UUID organizationId, UUID resourceId);

    List<Rule> loadRules(UUID organizationId, UUID aclId, String action);

    List<DimensionValue> loadPolicyScopes(UUID resourceId);

    boolean hasTaskGrant(UUID organization, UUID caseId, UUID taskId, UUID department, String action);

    List<Dependency> loadDependencies(UUID resourceId);

    /** Batch forms of the loads above for evaluating many resources at once (review P2-7). */
    java.util.Map<UUID, Policy> loadPolicies(UUID organizationId, List<UUID> resourceIds);

    /** Keyed by "aclId|action". */
    java.util.Map<String, List<Rule>> loadRulesFor(UUID organizationId, List<UUID> aclIds, List<String> actions);

    java.util.Map<UUID, List<DimensionValue>> loadPolicyScopesFor(List<UUID> resourceIds);

    java.util.Map<UUID, List<Dependency>> loadDependenciesFor(List<UUID> resourceIds);

    /** Current ACEs that name one of the principals, for the given actions (search filter). */
    List<Ace> loadAces(UUID organizationId, java.util.Collection<UUID> principals, java.util.Collection<String> actions);

    long loadEpoch(UUID organizationId);

    record Subject(UUID personId, UUID departmentId, Integer clearance) {
    }

    record Policy(UUID resourceId, UUID aclId, long revision, Integer classification, boolean blocked,
                  UUID parentId, String resourceType, String departmentMode, String customerMode, String projectMode) {
    }

    record Rule(UUID principalId, String effect, UUID emergencyGrantId, UUID grantedResourceId, UUID requesterId) {
    }

    record DimensionValue(String dimension, UUID id) {
    }

    record Dependency(UUID resourceId, String action) {
    }

    record Ace(UUID aclId, String action, String effect, UUID emergencyGrantId) {
    }
}
