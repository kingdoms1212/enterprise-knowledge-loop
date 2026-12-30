// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S090] 2026-12-30 권한 조건 SQL을 검색 DAO에서 꺼내 목록 조회(READ)와 함께 씀
package com.ekl.common.acl;

import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The permission condition as plain comparisons (ADR15, design 6.5.2). Core computed the ACL id sets, clearance and
 * scope values; this condition only compares policy columns with them. It decides like
 * AuthorizationBlo.evaluatePolicy: allowed ACL, not blocked, classification within clearance, scope values under
 * RESTRICTED modes, no DENY, blocked, archived or missing policy on the ancestor path, and every source (closure)
 * readable under the same conditions for its required action. Missing lookup rows for the current parent or a direct
 * dependency make the resource not allowed.
 *
 * <p>Parameter names are {@code prefix + name}: {@code org}, the root ACL set and the ancestor DENY set named by the
 * caller, {@code clearance}, {@code department_scopes}, {@code customer_scopes}, {@code project_scopes},
 * {@code source_grants}, {@code source_denials}.
 */
public final class AccessConditions {
    private AccessConditions() {
    }

    /** The condition on the policy row {@code p} (an alias of iam.resource_policies). */
    public static String permitted(String p, String prefix, String rootAcls, String deniedAcls) {
        var sp = "sp";
        return " " + """
                %1$s.organization_id = :%2$sorg
                and %1$s.acl_id in (select unnest(cast(:%3$s as uuid[])))
                and not %1$s.blocked
                and coalesce(%1$s.classification_level <= :%2$sclearance, false)
                and %4$s
                and %5$s
                and %6$s
                and not exists (
                    select 1 from iam.resource_dependencies dep
                     where dep.resource_id = %1$s.resource_id and dep.released_by_review_id is null
                       and not exists (select 1 from iam.resource_dependency_closure dc
                                        where dc.resource_id = dep.resource_id
                                          and dc.source_resource_id = dep.depends_on_resource_id
                                          and dc.action = dep.required_action))
                and not exists (
                    select 1 from iam.resource_dependency_closure c
                      left join iam.resource_policies %7$s on %7$s.resource_id = c.source_resource_id
                           and %7$s.organization_id = %1$s.organization_id
                     where c.resource_id = %1$s.resource_id
                       and (%7$s.resource_id is null or %7$s.resource_id = %1$s.resource_id or %7$s.blocked
                            or not coalesce(%7$s.classification_level <= :%2$sclearance, false)
                            or (c.action || ':' || cast(%7$s.acl_id as text)) not in (select unnest(cast(:%2$ssource_grants as text[])))
                            or not (%8$s) or not (%9$s) or not (%10$s)))
                """.formatted(p, prefix, rootAcls, live(p), scoped(p, prefix),
                path(p, "pp", "ap", "ap.acl_id in (select unnest(cast(:" + deniedAcls + " as uuid[])))"),
                sp, live(sp), scoped(sp, prefix),
                path(sp, "spp", "sap", "(c.action || ':' || cast(sap.acl_id as text)) in (select unnest(cast(:"
                        + prefix + "source_denials as text[])))"));
    }

    /** The policy row exists for the organization like AuthorizationDao.loadPolicy reads it. */
    public static String live(String policy) {
        return """
                exists (select 1 from iam.secured_resources s_%1$s where s_%1$s.id = %1$s.resource_id
                         and s_%1$s.organization_id = %1$s.organization_id)
                and exists (select 1 from iam.acls a_%1$s where a_%1$s.id = %1$s.acl_id
                         and a_%1$s.organization_id = %1$s.organization_id)
                and not exists (select 1 from intake.documents d_%1$s where d_%1$s.id = %1$s.resource_id
                         and d_%1$s.disposed_at is not null)
                and not exists (select 1 from intake.document_folders f_%1$s where f_%1$s.id = %1$s.resource_id
                         and f_%1$s.archived_at is not null)""".formatted(policy);
    }

    /** RESTRICTED dimensions need one of the subject's values; NOT_APPLICABLE needs none. */
    public static String scoped(String policy, String prefix) {
        return Stream.of("DEPARTMENT", "CUSTOMER", "PROJECT").map(dimension -> """
                (%1$s.%2$s_scope_mode = 'NOT_APPLICABLE' or (%1$s.%2$s_scope_mode = 'RESTRICTED' and exists (
                    select 1 from iam.resource_scope_values v_%1$s
                     where v_%1$s.resource_id = %1$s.resource_id and v_%1$s.dimension = '%3$s'
                       and coalesce(v_%1$s.department_id, v_%1$s.customer_id, v_%1$s.project_id)
                           = any(cast(:%4$s%2$s_scopes as uuid[])))))""".formatted(policy, dimension.toLowerCase(),
                        dimension, prefix))
                .collect(Collectors.joining("\n and "));
    }

    /** Every policy ancestor exists, is not blocked or archived, and carries no DENY for the subject. */
    public static String path(String policy, String paths, String ancestor, String denied) {
        return """
                (%1$s.parent_resource_id is null or exists (select 1 from iam.resource_policy_paths %2$s_p
                     where %2$s_p.resource_id = %1$s.resource_id and %2$s_p.ancestor_resource_id = %1$s.parent_resource_id))
                and not exists (select 1 from iam.resource_policy_paths %2$s
                     left join iam.resource_policies %3$s on %3$s.resource_id = %2$s.ancestor_resource_id
                          and %3$s.organization_id = %1$s.organization_id
                    where %2$s.resource_id = %1$s.resource_id
                      and (%3$s.resource_id is null or %3$s.blocked or %4$s or not (%5$s)))"""
                .formatted(policy, paths, ancestor, denied, live(ancestor));
    }

    /** PostgreSQL array literal; the values are UUIDs and permission codes, so no quoting is needed. */
    public static String uuids(java.util.Collection<java.util.UUID> values) {
        return values.stream().map(java.util.UUID::toString).sorted().collect(Collectors.joining(",", "{", "}"));
    }

    public static String pairs(java.util.Map<String, java.util.Set<java.util.UUID>> values) {
        return values.entrySet().stream().flatMap(entry -> entry.getValue().stream().map(acl -> entry.getKey() + ":" + acl))
                .sorted().collect(Collectors.joining(",", "{", "}"));
    }
}
