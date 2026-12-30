// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 Base 구조(BaseDao), 목록은 권한 조건 SQL 한 번으로
package com.ekl.core.issue.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.Table;
import com.ekl.core.issue.IssueWorkspace;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IssueWorkspaceDaoImpl extends BaseDao<IssueSummary> implements IssueWorkspaceDao {
    private static final String ROW = """
            i.id, i.issue_no, coalesce(case when i.pii_status = 'CLEANED' then i.clean_title end,
                                       case when i.pii_status is null then i.title end) as title,
            i.state, i.channel, i.pii_status, i.closed_reason, i.close_type, coalesce(i.received_at, i.created_at) as received_at,
            exists (select 1 from intake.source_datasets ds where ds.id = i.dataset_id
                     and ds.source_type = 'SYNTHETIC') as synthetic
            """;
    private static final String FROM = " from casework.issues i join iam.resource_policies p on p.resource_id = i.id ";
    private static final String READABLE = """
             where i.organization_id = :organizationId and i.id = :resourceId and p.organization_id = :organizationId
               and p.acl_id = :aclId and p.policy_revision = :policyRevision and not p.blocked
            """;
    private final JdbcClient jdbc;

    IssueWorkspaceDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("casework.issues", IssueSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public List<IssueWorkspace.Row> page(UUID organization, ReadAccess read, UUID after, int limit) {
        var readable = readableBy("i", read);
        var parameters = new HashMap<String, Object>(readable.parameters());
        parameters.put("org", organization);
        parameters.put("after", after);
        parameters.put("limit", limit);
        return queryList("select " + ROW + FROM + """
                 where i.organization_id = :org and p.organization_id = :org
                   and (cast(:after as uuid) is null or i.id > :after)
                   and""" + readable.sql() + """
                 order by i.id limit :limit
                """, parameters, (rs, index) -> row(rs));
    }

    @Override
    public Optional<DetailRow> findDetail(ResourceReadScope scope) {
        return jdbc.sql("select " + ROW + """
                       , case when i.pii_status = 'CLEANED' then i.clean_text end as clean_text,
                       i.product_code, i.urgency_hint, i.row_version, i.type_final, i.urgency_final, i.close_note,
                       i.handler_id, i.knowledge_requested, i.department_id, dept.name as department_name,
                       a.output_json ->> 'type_suggested' as proposed_type,
                       a.output_json ->> 'urgency_suggested' as proposed_urgency,
                       a.output_json ->> 'primary_department_id' as proposed_department,
                       a.output_json ->> 'mode' as proposal_mode,
                       a.output_json ->> 'reason' as proposal_reason,
                       coalesce((a.output_json ->> 'manual_check')::boolean, false) as proposal_manual_check,
                       a.prompt_version as proposal_prompt,
                       array(select jsonb_array_elements_text(coalesce(a.output_json -> 'related_department_ids', '[]')))
                           as proposal_related,
                       array(select (r ->> 'id')::uuid from jsonb_array_elements(coalesce(a.references_json, '[]')) r
                              where r ->> 'type' = 'KNOWLEDGE_VERSION') as proposal_references,
                       d.decision, d.reason, d.decided_at, o.result, o.summary, o.state as outcome_state,
                       exists (select 1 from casework.issue_department_tasks t where t.issue_id = i.id and t.required
                                  and t.status not in ('COMPLETED','CANCELLED')) as pending_tasks
                """ + FROM + """
                  left join iam.departments dept on dept.id = i.department_id and dept.organization_id = i.organization_id
                  left join lateral (
                      select output_json, references_json, prompt_version from casework.ai_analyses
                       where issue_id = i.id and task = 'CLASSIFY' and status = 'SUCCEEDED'
                       order by created_at desc, id desc limit 1
                  ) a on i.pii_status = 'CLEANED'
                  left join casework.human_decisions d on d.id = i.current_decision_id and d.issue_id = i.id
                  left join lateral (
                    select result, summary, state from casework.outcomes
                     where issue_id = i.id and decision_id = d.id and state <> 'INVALIDATED'
                     order by row_version desc, id desc limit 1
                  ) o on true
                """ + READABLE).params(scope.sqlParameters()).query((rs, index) -> {
                    var decisionTime = rs.getObject("decided_at", OffsetDateTime.class);
                    var decision = decisionTime == null ? null : new IssueWorkspace.Decision(rs.getString("decision"),
                            rs.getString("reason"), decisionTime);
                    var result = rs.getString("result");
                    var outcome = result == null ? null : new IssueWorkspace.Outcome(result, rs.getString("summary"),
                            rs.getString("outcome_state"));
                    var type = rs.getString("proposed_type");
                    var proposal = type == null ? null : new IssueWorkspace.Proposal(type, rs.getString("proposed_urgency"),
                            rs.getString("proposed_department"), rs.getString("proposal_mode"),
                            List.of((String[]) rs.getArray("proposal_related").getArray()),
                            java.util.Arrays.stream((UUID[]) rs.getArray("proposal_references").getArray())
                                    .map(id -> new IssueWorkspace.Reference(id, null)).toList(),
                            rs.getString("proposal_reason"), rs.getBoolean("proposal_manual_check"),
                            rs.getString("proposal_prompt"));
                    return new DetailRow(row(rs), rs.getString("clean_text"), rs.getString("product_code"),
                            rs.getString("urgency_hint"), rs.getLong("row_version"), proposal,
                            rs.getObject("department_id", UUID.class), rs.getString("department_name"),
                            rs.getString("type_final"), rs.getString("urgency_final"), rs.getString("close_note"),
                            decision, outcome, rs.getBoolean("pending_tasks"), rs.getObject("handler_id", UUID.class),
                            rs.getBoolean("knowledge_requested"));
                }).optional();
    }

    @Override
    public List<IssueWorkspace.Link> links(UUID organization, UUID issue) {
        return jdbc.sql("""
                select l.id, l.link_type, case when l.from_issue_id = :issue then 'OUT' else 'IN' end as direction,
                       o.id as other, o.issue_no, coalesce(case when o.pii_status = 'CLEANED' then o.clean_title end,
                                                           case when o.pii_status is null then o.title end) as title,
                       o.state, l.note
                  from casework.issue_links l
                  join casework.issues o on o.id = case when l.from_issue_id = :issue then l.to_issue_id else l.from_issue_id end
                 where l.organization_id = :org and l.removed_at is null
                   and (l.from_issue_id = :issue or l.to_issue_id = :issue)
                 order by l.created_at, l.id
                """).param("org", organization).param("issue", issue)
                .query((rs, i) -> new IssueWorkspace.Link(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getObject(4, UUID.class), rs.getLong(5), rs.getString(6), rs.getString(7), rs.getString(8)))
                .list();
    }

    @Override
    public Optional<RawInput> rawInput(ResourceReadScope scope) {
        return jdbc.sql("select i.title, b.blob_key, b.sha256 " + FROM + """
                join intake.blobs b on b.blob_key = i.raw_blob_key and b.state = 'ACTIVE' and b.zone = 'RAW_SENSITIVE'
                """ + READABLE).params(scope.sqlParameters())
                .query((row, index) -> new RawInput(row.getString(1), row.getString(2), row.getBytes(3))).optional();
    }

    @Override
    public List<SimilarInput> similarPool(UUID organization, UUID issue, int limit) {
        return jdbc.sql("select " + ROW + """
                       , left(i.clean_text, 400) as snippet
                  from casework.issues i
                 where i.organization_id = :org and i.id <> :issue and i.pii_status = 'CLEANED'
                   and coalesce(i.closed_reason, '') <> 'DUPLICATE'
                 order by coalesce(i.received_at, i.created_at) desc, i.id
                 limit :limit
                """).param("org", organization).param("issue", issue).param("limit", limit)
                .query((rs, index) -> new SimilarInput(row(rs), rs.getString("snippet"))).list();
    }

    private IssueWorkspace.Row row(ResultSet rs) throws SQLException {
        return new IssueWorkspace.Row(rs.getObject("id", UUID.class), rs.getLong("issue_no"), rs.getString("title"),
                rs.getString("state"), rs.getString("channel"), rs.getString("pii_status"), rs.getString("closed_reason"),
                rs.getString("close_type"), rs.getObject("received_at", OffsetDateTime.class), rs.getBoolean("synthetic"));
    }

    @Override
    public List<IssueWorkspace.Reference> knowledgeTitles(UUID organization, List<UUID> versions) {
        if (versions.isEmpty()) return List.of();
        return jdbc.sql("""
                select v.id, k.title from knowledge.knowledge_versions v join knowledge.knowledge k on k.id = v.knowledge_id
                 where k.organization_id = :org and v.id in (:ids) and v.state = 'PUBLISHED'
                """).param("org", organization).param("ids", versions)
                .query((rs, index) -> new IssueWorkspace.Reference(rs.getObject(1, UUID.class), rs.getString(2))).list();
    }
}
