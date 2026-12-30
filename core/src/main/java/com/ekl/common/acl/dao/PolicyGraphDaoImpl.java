// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S052] 2026-12-09 원장과 검색 조회 표의 정합성 점검
// [S091] 2026-12-30 표 소유: Base 밖 예외(자원 의존 장부와 경로·의존 닫힘 표), 소유 표를 @OwnsTables로 밝힘
package com.ekl.common.acl.dao;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import com.ekl.framework.dao.OwnsTables;
import org.springframework.stereotype.Repository;

/**
 * Plain SQL run by Core (no trigger, no database function, ADR14). A cycle or a chain deeper than 128 is stored as
 * the sentinel id, which has no policy row, so search treats the resource as not allowed like the per-resource
 * evaluation does. The same statements back-filled V31.
 */
@Repository
@OwnsTables({"iam.resource_dependencies", "iam.resource_policy_paths", "iam.resource_dependency_closure"})
class PolicyGraphDaoImpl implements PolicyGraphDao {
    static final String SENTINEL = "00000000-0000-0000-0000-000000000000";
    private final JdbcClient jdbc;

    PolicyGraphDaoImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void refreshPaths(Collection<UUID> resourceIds) {
        if (resourceIds.isEmpty()) return;
        var targets = jdbc.sql("""
                with recursive below(resource_id) as (
                    select resource_id from iam.resource_policies where resource_id in (select unnest(cast(:ids as uuid[])))
                  union
                    select rp.resource_id from iam.resource_policies rp join below b on rp.parent_resource_id = b.resource_id
                )
                select resource_id from below
                union
                select resource_id from iam.resource_policy_paths where ancestor_resource_id in (select unnest(cast(:ids as uuid[])))
                """).param("ids", array(resourceIds)).query(UUID.class).list();
        if (targets.isEmpty()) return;
        var ids = array(targets);
        jdbc.sql("delete from iam.resource_policy_paths where resource_id in (select unnest(cast(:ids as uuid[])))")
                .param("ids", ids).update();
        jdbc.sql(expectedPaths("rp.resource_id in (select unnest(cast(:ids as uuid[])))") + """
                insert into iam.resource_policy_paths (resource_id, ancestor_resource_id, ancestor_acl_id, depth)
                select resource_id, ancestor_resource_id, ancestor_acl_id, depth from expected
                on conflict do nothing
                """).param("ids", ids).param("sentinel", SENTINEL).update();
    }

    @Override
    public void refreshDependencies(Collection<UUID> resourceIds) {
        if (resourceIds.isEmpty()) return;
        var targets = jdbc.sql("""
                with recursive above(resource_id) as (
                    select unnest(cast(:ids as uuid[]))
                  union
                    select d.resource_id from iam.resource_dependencies d join above a on d.depends_on_resource_id = a.resource_id
                )
                select resource_id from above
                union
                select resource_id from iam.resource_dependency_closure where source_resource_id in (select unnest(cast(:ids as uuid[])))
                """).param("ids", array(resourceIds)).query(UUID.class).list();
        var ids = array(targets);
        jdbc.sql("delete from iam.resource_dependency_closure where resource_id in (select unnest(cast(:ids as uuid[])))")
                .param("ids", ids).update();
        jdbc.sql(expectedDependencies("d.resource_id in (select unnest(cast(:ids as uuid[])))") + """
                insert into iam.resource_dependency_closure (resource_id, source_resource_id, action)
                select resource_id, source_resource_id, action from expected
                on conflict do nothing
                """).param("ids", ids).param("sentinel", SENTINEL).update();
    }

    /**
     * Compares the stored rows with what the ledger (resource_policies.parent_resource_id and acl_id) gives now, in
     * both directions, and returns the resources whose rows differ. Uses the same walk as refreshPaths.
     */
    @Override
    public List<UUID> driftedPaths(int limit) {
        return jdbc.sql(expectedPaths("true") + """
                , diff as (
                    (select resource_id, ancestor_resource_id, ancestor_acl_id, depth from expected
                     except
                     select resource_id, ancestor_resource_id, ancestor_acl_id, depth from iam.resource_policy_paths)
                    union all
                    (select resource_id, ancestor_resource_id, ancestor_acl_id, depth from iam.resource_policy_paths
                     except
                     select resource_id, ancestor_resource_id, ancestor_acl_id, depth from expected)
                )
                select distinct resource_id from diff order by resource_id limit :limit
                """).param("sentinel", SENTINEL).param("limit", limit).query(UUID.class).list();
    }

    /** Same comparison for the dependency closure against resource_dependencies. */
    @Override
    public List<UUID> driftedDependencies(int limit) {
        return jdbc.sql(expectedDependencies("true") + """
                , diff as (
                    (select resource_id, source_resource_id, action from expected
                     except
                     select resource_id, source_resource_id, action from iam.resource_dependency_closure)
                    union all
                    (select resource_id, source_resource_id, action from iam.resource_dependency_closure
                     except
                     select resource_id, source_resource_id, action from expected)
                )
                select distinct resource_id from diff order by resource_id limit :limit
                """).param("sentinel", SENTINEL).param("limit", limit).query(UUID.class).list();
    }

    /** CTE "expected": the ancestor rows the ledger gives for the resources matching the condition on rp. */
    private static String expectedPaths(String condition) {
        return """
                with recursive walk(resource_id, node_id, depth) as (
                    select rp.resource_id, rp.parent_resource_id, 1
                      from iam.resource_policies rp
                     where %s and rp.parent_resource_id is not null
                  union all
                    select w.resource_id, rp.parent_resource_id, w.depth + 1
                      from walk w join iam.resource_policies rp on rp.resource_id = w.node_id
                     where rp.parent_resource_id is not null and w.depth < 128
                ) cycle node_id set looped using trail,
                expected as (
                    select distinct on (w.resource_id, ancestor_resource_id) w.resource_id,
                           case when w.looped or w.node_id = w.resource_id or w.depth = 128
                                then cast(:sentinel as uuid) else w.node_id end as ancestor_resource_id,
                           case when w.looped or w.node_id = w.resource_id or w.depth = 128 then null else a.acl_id end
                                as ancestor_acl_id,
                           w.depth
                      from walk w left join iam.resource_policies a on a.resource_id = w.node_id
                     order by w.resource_id, ancestor_resource_id, w.depth
                )
                """.formatted(condition);
    }

    /** CTE "expected": the source rows the ledger gives for the dependencies matching the condition on d. */
    private static String expectedDependencies(String condition) {
        return """
                with recursive walk(resource_id, source_id, action, depth) as (
                    select d.resource_id, d.depends_on_resource_id, d.required_action, 1
                      from iam.resource_dependencies d
                     where %s and d.released_by_review_id is null
                  union all
                    select w.resource_id, d.depends_on_resource_id, d.required_action, w.depth + 1
                      from walk w join iam.resource_dependencies d on d.resource_id = w.source_id
                       and d.released_by_review_id is null
                     where w.depth < 128
                ) cycle source_id set looped using trail,
                expected as (
                    select distinct resource_id,
                           case when looped or depth = 128 then cast(:sentinel as uuid) else source_id end as source_resource_id,
                           action
                      from walk
                )
                """.formatted(condition);
    }

    private static String array(Collection<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
    }

    @Override
    public void addDependency(UUID resource, UUID dependsOn) {
        jdbc.sql("""
                insert into iam.resource_dependencies (resource_id, depends_on_resource_id, required_action)
                values (:version, :source, 'READ') on conflict do nothing
                """).param("version", resource).param("source", dependsOn).update();
    }

    @Override
    public void copyDependencies(UUID from, UUID to) {
        jdbc.sql("""
                insert into iam.resource_dependencies (resource_id, depends_on_resource_id, required_action)
                select :revision, depends_on_resource_id, required_action
                  from iam.resource_dependencies where resource_id = :published
                on conflict do nothing
                """).param("revision", to).param("published", from).update();
    }

    @Override
    public void dropUnusedDocumentDependency(UUID version, UUID document) {
        jdbc.sql("""
                delete from iam.resource_dependencies dep
                 where dep.resource_id = :version and dep.depends_on_resource_id = :document
                   and not exists (select 1 from knowledge.knowledge_sources s
                                    join intake.document_versions dv on dv.id = s.document_version_id
                                   where s.version_id = :version and dv.document_id = :document)
                """).param("version", version).param("document", document).update();
    }
}
