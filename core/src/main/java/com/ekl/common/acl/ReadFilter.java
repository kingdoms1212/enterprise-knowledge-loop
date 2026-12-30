// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 목록 조회 권한을 ACL id 집합으로: 후보마다 판정하던 것을 SQL 한 번으로
package com.ekl.common.acl;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.ekl.framework.dao.Condition;
import com.ekl.framework.dao.ReadAccess;

/**
 * READ for lists, computed by Core once per request from the subject's principals and the ACEs that name them (the
 * READ form of {@link SearchFilter}, ADR15): ACLs with a normal READ ALLOW and no READ DENY, READ DENYs for the
 * ancestor path, per-action source grants and denials, clearance and scope values. It allows what
 * AuthorizationBlo.readableScopes allows: a normal grant only, so emergency access never lists a resource.
 */
public record ReadFilter(UUID organizationId, Set<UUID> readAclIds, Set<UUID> deniedAclIds,
                         Map<String, Set<UUID>> sourceAclIds, Map<String, Set<UUID>> sourceDeniedAclIds,
                         Integer clearance, Set<SearchFilter.Scope> scopes) implements ReadAccess {
    private static final String CONDITION = "exists (select 1 from iam.resource_policies __rp where __rp.resource_id = %s"
            + " and " + AccessConditions.permitted("__rp", "__rf_", "__rf_read_acls", "__rf_denied_acls") + ")";

    public ReadFilter {
        Objects.requireNonNull(organizationId);
        readAclIds = Set.copyOf(readAclIds);
        deniedAclIds = Set.copyOf(deniedAclIds);
        sourceAclIds = Map.copyOf(sourceAclIds);
        sourceDeniedAclIds = Map.copyOf(sourceDeniedAclIds);
        scopes = Set.copyOf(scopes);
    }

    /** Nothing is readable: no assignment, no READ role action, no clearance or no matching ACE. */
    public static ReadFilter empty(UUID organizationId) {
        return new ReadFilter(organizationId, Set.of(), Set.of(), Map.of(), Map.of(), null, Set.of());
    }

    public boolean isEmpty() {
        return readAclIds.isEmpty() || clearance == null;
    }

    @Override
    public Condition condition(String resourceExpression) {
        if (isEmpty()) return new Condition("false", Map.of());
        var parameters = new HashMap<String, Object>();
        parameters.put("__rf_org", organizationId);
        parameters.put("__rf_read_acls", AccessConditions.uuids(readAclIds));
        parameters.put("__rf_denied_acls", AccessConditions.uuids(deniedAclIds));
        parameters.put("__rf_clearance", clearance);
        for (var dimension : new String[] {"DEPARTMENT", "CUSTOMER", "PROJECT"}) {
            parameters.put("__rf_" + dimension.toLowerCase() + "_scopes", AccessConditions.uuids(scopes.stream()
                    .filter(scope -> scope.dimension().equals(dimension)).map(SearchFilter.Scope::id).toList()));
        }
        parameters.put("__rf_source_grants", AccessConditions.pairs(sourceAclIds));
        parameters.put("__rf_source_denials", AccessConditions.pairs(sourceDeniedAclIds));
        return new Condition(CONDITION.formatted(resourceExpression), parameters);
    }
}
