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
 * One action (READ for lists, or another action such as DOCUMENT_MANAGE) as SQL, computed by Core once per request from the subject's principals and the ACEs that name them (the
 * READ form of {@link SearchFilter}, ADR15): ACLs with a normal READ ALLOW and no READ DENY, READ DENYs for the
 * ancestor path, per-action source grants and denials, clearance and scope values. For READ it allows what
 * AuthorizationBlo.readableScopes allows, for another action what AuthorizationBlo.check allows: a normal grant only,
 * so emergency access never lists a resource.
 */
public record ReadFilter(String action, UUID organizationId, Set<UUID> readAclIds, Set<UUID> deniedAclIds,
                         Map<String, Set<UUID>> sourceAclIds, Map<String, Set<UUID>> sourceDeniedAclIds,
                         Integer clearance, Set<SearchFilter.Scope> scopes) implements ReadAccess {
    public ReadFilter {
        if (action == null || !action.matches("[A-Z_]{1,40}")) throw new IllegalArgumentException("action");
        Objects.requireNonNull(organizationId);
        readAclIds = Set.copyOf(readAclIds);
        deniedAclIds = Set.copyOf(deniedAclIds);
        sourceAclIds = Map.copyOf(sourceAclIds);
        sourceDeniedAclIds = Map.copyOf(sourceDeniedAclIds);
        scopes = Set.copyOf(scopes);
    }

    /** Nothing is readable: no assignment, no READ role action, no clearance or no matching ACE. */
    public static ReadFilter empty(String action, UUID organizationId) {
        return new ReadFilter(action, organizationId, Set.of(), Set.of(), Map.of(), Map.of(), null, Set.of());
    }

    public boolean isEmpty() {
        return readAclIds.isEmpty() || clearance == null;
    }

    @Override
    public Condition condition(String resourceExpression) {
        if (isEmpty()) return new Condition("false", Map.of());
        // Parameter names carry the action, so a READ and a DOCUMENT_MANAGE condition fit in one statement.
        var prefix = "__" + action.toLowerCase() + "_";
        var policy = "__" + action.toLowerCase();
        var parameters = new HashMap<String, Object>();
        parameters.put(prefix + "org", organizationId);
        parameters.put(prefix + "acls", AccessConditions.uuids(readAclIds));
        parameters.put(prefix + "denied_acls", AccessConditions.uuids(deniedAclIds));
        parameters.put(prefix + "clearance", clearance);
        for (var dimension : new String[] {"DEPARTMENT", "CUSTOMER", "PROJECT"}) {
            parameters.put(prefix + dimension.toLowerCase() + "_scopes", AccessConditions.uuids(scopes.stream()
                    .filter(scope -> scope.dimension().equals(dimension)).map(SearchFilter.Scope::id).toList()));
        }
        parameters.put(prefix + "source_grants", AccessConditions.pairs(sourceAclIds));
        parameters.put(prefix + "source_denials", AccessConditions.pairs(sourceDeniedAclIds));
        return new Condition("exists (select 1 from iam.resource_policies " + policy + " where " + policy
                + ".resource_id = " + resourceExpression + " and "
                + AccessConditions.permitted(policy, prefix, prefix + "acls", prefix + "denied_acls") + ")", parameters);
    }
}
