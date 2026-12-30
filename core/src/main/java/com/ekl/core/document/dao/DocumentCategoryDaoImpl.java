// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리): AI 제안과 사람 확정
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.document.dao;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.ai.DocumentCategoryPort;
import com.ekl.core.document.DocumentCategory;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.common.document.DocumentRow;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DocumentCategoryDaoImpl extends BaseDao<DocumentRow> implements DocumentCategoryDao {
    private final JdbcClient jdbc;

    DocumentCategoryDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("intake.documents", DocumentRow.class).secured().liveWhenNull("disposed_at"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<DocumentCategory.Job> next(List<UUID> skipped, int maxText) {
        return jdbc.sql("""
                select v.id, d.id, d.title,
                       left(coalesce((select string_agg(s.segment->>'text', E'\\n' order by s.ordinal)
                                        from jsonb_array_elements(v.parse_result) with ordinality as s(segment, ordinal)),
                                     ''), :max)
                  from intake.documents d
                  join intake.document_versions v on v.id = d.current_version_id and v.document_id = d.id
                 where d.disposed_at is null and v.parse_status = 'PARSED'
                   and not exists (select 1 from intake.document_category_suggestions s where s.document_version_id = v.id)
                   and not (v.id = any(cast(:skipped as uuid[])))
                 order by v.created_at, v.id limit 1
                """).param("max", maxText).param("skipped", skipped.toArray(UUID[]::new))
                .query((row, i) -> new DocumentCategory.Job(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getString(3), row.getString(4))).optional();
    }

    @Override
    public boolean store(DocumentCategory.Job job, DocumentCategoryPort.CategorySuggestion suggestion) {
        return jdbc.sql("""
                insert into intake.document_category_suggestions (document_version_id, document_id, category, reason,
                    flags, mode, model, prompt_version_id)
                select :version, :document, :category, :reason, cast(:flags as text[]), :mode, :model, :prompt
                 where exists (select 1 from intake.documents
                                where id = :document and current_version_id = :version and disposed_at is null)
                on conflict (document_version_id) do nothing
                """).param("version", job.version()).param("document", job.document())
                .param("category", suggestion.category()).param("reason", suggestion.reason())
                .param("flags", suggestion.flags().toArray(String[]::new)).param("mode", suggestion.mode())
                .param("model", suggestion.model()).param("prompt", suggestion.promptVersionId()).update() == 1;
    }

    @Override
    public Optional<UUID> lockDepartment(UUID organization, UUID document) {
        return jdbc.sql("""
                select d.owner_department_id from intake.documents d join iam.secured_resources r on r.id = d.id
                 where r.organization_id = :org and d.id = :id and d.disposed_at is null
                 for update of d
                """).param("org", organization).param("id", document).query(UUID.class).optional();
    }

    @Override
    public Optional<String> confirmed(UUID document) {
        return jdbc.sql("select category from intake.documents where id = :id").param("id", document)
                .query((row, i) -> Optional.ofNullable(row.getString(1))).optional().flatMap(value -> value);
    }

    @Override
    public Optional<DocumentCategory.Suggestion> currentSuggestion(UUID document) {
        return jdbc.sql("""
                select s.category, s.reason, s.flags, s.mode, s.created_at
                  from intake.documents d
                  join intake.document_category_suggestions s on s.document_version_id = d.current_version_id
                 where d.id = :id
                """).param("id", document)
                .query((row, i) -> new DocumentCategory.Suggestion(row.getString(1), row.getString(2),
                        Arrays.asList((String[]) row.getArray(3).getArray()), row.getString(4),
                        row.getObject(5, OffsetDateTime.class))).optional();
    }

    @Override
    public Optional<DocumentCategory.View> view(UUID document) {
        var suggestion = currentSuggestion(document).orElse(null);
        return jdbc.sql("""
                select category, category_decided_at, category_override_reason from intake.documents where id = :id
                """).param("id", document)
                .query((row, i) -> new DocumentCategory.View(row.getString(1), row.getObject(2, OffsetDateTime.class),
                        row.getString(3), suggestion, false)).optional();
    }

    @Override
    public boolean decide(UUID document, String category, String expected, String overrideReason, UUID actor) {
        return jdbc.sql("""
                update intake.documents
                   set category = :category, category_decided_by = :actor, category_decided_at = now(),
                       category_override_reason = :reason
                 where id = :id and disposed_at is null and category is not distinct from :expected
                """).param("id", document).param("category", category).param("actor", actor)
                .param("reason", overrideReason).param("expected", expected).update() == 1;
    }

    @Override
    public void audit(SessionContext session, UUID document, String before, String after) {
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, actor_assignment_id, context_revision, action,
                    target_type, target_resource_id, decision, before_meta, after_meta)
                values (:org, :actor, :assignment, :revision, 'DOCUMENT_CATEGORY_DECIDE', 'DOCUMENT', :target, 'ALLOW',
                    cast(:before as jsonb), cast(:after as jsonb))
                """).param("org", session.organizationId()).param("actor", session.accountId())
                .param("assignment", session.assignmentId()).param("revision", session.contextRevision())
                .param("target", document).param("before", before).param("after", after).update();
    }
}
