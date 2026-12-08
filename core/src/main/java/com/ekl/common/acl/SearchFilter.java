// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The values search compares resource policies with, computed by Core once per request from the subject's principals
 * and the ACEs that name them (ADR15, design 6.5.2). Its size depends on the number of ACLs the person appears in, not
 * on the number of resources. Search SQL only compares columns with these values; the rules (DENY first, both READ
 * and SEARCH, no emergency ACE) are applied here in Java.
 *
 * @param searchAclIds       ACLs with a normal READ and SEARCH ALLOW for the subject and no READ or SEARCH DENY
 * @param readAclIds         ACLs with a normal READ ALLOW and no READ DENY (dependency sources)
 * @param deniedAclIds       ACLs with a READ or SEARCH DENY for the subject (checked on every policy ancestor)
 * @param sourceAclIds       per action: ACLs with a normal ALLOW and no DENY, for sources that need that action
 * @param sourceDeniedAclIds per action: ACLs with a DENY, checked on the policy ancestors of such sources
 * @param clearance          the subject's clearance level; resources above it are not searchable
 * @param scopes             department, customer and project values the subject may see under RESTRICTED modes
 * @param epoch              policy epoch the values were computed at
 */
public record SearchFilter(UUID organizationId, Set<UUID> searchAclIds, Set<UUID> readAclIds, Set<UUID> deniedAclIds,
                           Map<String, Set<UUID>> sourceAclIds, Map<String, Set<UUID>> sourceDeniedAclIds,
                           Integer clearance, Set<Scope> scopes, long epoch) {
    public SearchFilter {
        Objects.requireNonNull(organizationId);
        searchAclIds = Set.copyOf(searchAclIds);
        readAclIds = Set.copyOf(readAclIds);
        deniedAclIds = Set.copyOf(deniedAclIds);
        sourceAclIds = Map.copyOf(sourceAclIds);
        sourceDeniedAclIds = Map.copyOf(sourceDeniedAclIds);
        scopes = Set.copyOf(scopes);
    }

    /** Nothing is searchable: no assignment, no READ and SEARCH role action, no clearance or no matching ACE. */
    public static SearchFilter empty(UUID organizationId, long epoch) {
        return new SearchFilter(organizationId, Set.of(), Set.of(), Set.of(), Map.of(), Map.of(), null, Set.of(), epoch);
    }

    public boolean isEmpty() {
        return searchAclIds.isEmpty() || clearance == null;
    }

    public Set<UUID> scopeValues(String dimension) {
        return scopes.stream().filter(scope -> scope.dimension().equals(dimension)).map(Scope::id)
                .collect(Collectors.toUnmodifiableSet());
    }

    public record Scope(String dimension, UUID id) {
    }
}
