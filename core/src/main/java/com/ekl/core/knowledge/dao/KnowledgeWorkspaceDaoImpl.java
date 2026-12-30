// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S013] 2026-11-29 출처 개정 시 지식을 숨기지 않고 재검토 표시
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.knowledge.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.knowledge.KnowledgeWorkspace;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class KnowledgeWorkspaceDaoImpl extends BaseDao<KnowledgeVersionSummary> implements KnowledgeWorkspaceDao {
    private static final String SCOPED = """
            from knowledge.knowledge_versions v
            join knowledge.knowledge k on k.id = v.knowledge_id
            join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
            where v.id = :version and k.organization_id = :org and p.acl_id = :acl
              and p.policy_revision = :policy and not p.blocked
            """;
    private static final String ROW = "select v.id, k.id, k.title, v.version_no, v.kind, v.state ";
    private final JdbcClient jdbc;

    KnowledgeWorkspaceDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.knowledge_versions", KnowledgeVersionSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public List<UUID> candidates(UUID organization, UUID account, UUID after, int limit) {
        return jdbc.sql("""
                select v.id from knowledge.knowledge_versions v
                join knowledge.knowledge k on k.id = v.knowledge_id
                where k.organization_id = :org and v.created_by = :account
                  and v.state in ('DRAFT', 'REVIEW', 'APPROVED')
                  and (cast(:after as uuid) is null or v.id > :after)
                order by v.id limit :limit
                """).param("org", organization).param("account", account).param("after", after)
                .param("limit", limit).query(UUID.class).list();
    }

    @Override
    public List<UUID> reviewCandidates(UUID organization, UUID assignment, UUID after, int limit) {
        return jdbc.sql("""
                select l.version_id from knowledge.approval_lines l
                  join knowledge.approval_line_steps s on s.line_id = l.id and s.state = 'OPEN'
                  join iam.assignments a on a.department_id = s.department_id and a.organization_id = l.organization_id
                where l.organization_id = :org and l.state = 'IN_PROGRESS' and a.id = :assignment
                  and (cast(:after as uuid) is null or l.version_id > :after)
                order by l.version_id limit :limit
                """).param("org", organization).param("assignment", assignment).param("after", after)
                .param("limit", limit).query(UUID.class).list();
    }

    @Override
    public Optional<KnowledgeWorkspace.Row> row(ResourceReadScope scope) {
        return scoped(ROW + SCOPED, scope).query((result, index) -> rowOf(result)).optional();
    }

    @Override
    public Optional<StoredDetail> detail(ResourceReadScope scope) {
        return scoped(ROW + ", v.body, v.row_version, v.created_by, p.owner_department_id " + SCOPED, scope)
                .query((result, index) -> new StoredDetail(rowOf(result), result.getString(7), result.getLong(8),
                        result.getObject(9, UUID.class), result.getObject(10, UUID.class))).optional();
    }

    @Override
    public Optional<KnowledgeWorkspace.AiDraft> aiDraft(UUID version) {
        return jdbc.sql("""
                select o.drafted_by, a.status, a.output_json ->> 'model', a.prompt_version, a.output_json ->> 'title',
                       a.output_json ->> 'body', a.error_code,
                       a.status = 'SUCCEEDED' and (v.body is distinct from a.output_json ->> 'body'
                         or k.title is distinct from a.output_json ->> 'title'), a.created_at
                  from knowledge.issue_draft_origins o
                  join casework.ai_analyses a on a.id = o.ai_analysis_id and a.issue_id = o.issue_id
                  join knowledge.knowledge_versions v on v.id = o.version_id
                  join knowledge.knowledge k on k.id = v.knowledge_id
                 where o.version_id = :version
                """).param("version", version).query((r, i) -> new KnowledgeWorkspace.AiDraft(r.getString(1),
                        r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7),
                        r.getBoolean(8), r.getObject(9, java.time.OffsetDateTime.class))).optional();
    }

    @Override
    public List<KnowledgeWorkspace.Source> liveSources(UUID version) {
        return jdbc.sql("""
                select d.id, c.id, coalesce(d.title, c.title), dv.version_no, s.source_locator ->> 'location',
                       d.id is null or (dv.publish_state = 'PUBLISHED' and d.published_version_id = dv.id) as current,
                       s.id, s.source_role
                from knowledge.knowledge_sources s
                left join intake.document_versions dv on dv.id = s.document_version_id
                left join intake.documents d on d.id = dv.document_id
                left join casework.outcomes o on o.id = s.outcome_id and o.issue_id = s.issue_id
                left join casework.issues c on c.id = o.issue_id
                where s.version_id = :version and (
                    (d.id is not null and d.disposed_at is null)
                    or (c.state = 'CLOSED' and (o.state = 'VERIFIED' or (o.state = 'DRAFT'
                         and o.decision_id = c.current_decision_id and exists (select 1 from knowledge.issue_draft_origins a
                          where a.issue_id = c.id and a.version_id = s.version_id)
                         and exists (select 1 from knowledge.knowledge_versions w
                          where w.id = s.version_id and w.state in ('DRAFT','REVIEW'))))))
                order by s.id
                """).param("version", version).query((r, index) -> new KnowledgeWorkspace.Source(
                r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getString(3),
                r.getObject(4, Integer.class), r.getString(5), r.getBoolean(6), r.getObject(7, UUID.class),
                r.getString(8))).list();
    }

    @Override
    public int sourceCount(UUID version) {
        return jdbc.sql("select count(*) from knowledge.knowledge_sources where version_id = :version")
                .param("version", version).query(Integer.class).single();
    }

    private JdbcClient.StatementSpec scoped(String sql, ResourceReadScope scope) {
        return jdbc.sql(sql).param("version", scope.resourceId()).param("org", scope.organizationId())
                .param("acl", scope.aclId()).param("policy", scope.policyRevision());
    }

    private static KnowledgeWorkspace.Row rowOf(java.sql.ResultSet r) throws java.sql.SQLException {
        return new KnowledgeWorkspace.Row(r.getObject(1, UUID.class), r.getObject(2, UUID.class),
                r.getString(3), r.getInt(4), r.getString(5), r.getString(6));
    }
}
