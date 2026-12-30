// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: KnowledgeCommandDao와 초안·개정의 쓰기를 합쳐 지식 판·지식·출처·편집 이력·재사용 표의 유일한 쓰기 DAO로(자원 의존은 PolicyGraphDao)
package com.ekl.core.knowledge.dao;

import com.ekl.core.knowledge.SourcePolicy;
import com.ekl.core.knowledge.LockedVersion;
import com.ekl.core.knowledge.KnowledgeRevisionPublished;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import java.util.UUID;

@Repository
class KnowledgeDaoImpl extends BaseDao<KnowledgeVersionSummary> implements KnowledgeDao {
    private final JdbcClient jdbc;

    KnowledgeDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.knowledge_versions", KnowledgeVersionSummary.class).secured().owns(
                "knowledge.knowledge", "knowledge.knowledge_sources", "knowledge.knowledge_version_edits",
                "knowledge.issue_draft_origins", "knowledge.knowledge_reuse"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LockedVersion> lock(UUID organization, UUID id, UUID version) {
        return jdbc.sql("""
                select v.state, v.row_version, p.acl_id from knowledge.knowledge_versions v
                  join knowledge.knowledge k on k.id = v.knowledge_id
                  join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
                 where k.id = :id and k.organization_id = :org and v.id = :version for update of k, v, p
                """).param("id", id).param("org", organization).param("version", version)
                .query((row, index) -> new LockedVersion(row.getString(1), row.getLong(2),
                        row.getObject(3, UUID.class))).optional();
    }

    @Override
    public void retire(UUID id, UUID version, long revision, String reason) {
        updateWhere(Values.of("state", "RETIRED")
                .and("retired_reason", "RETIRED")
                .and("retire_note", reason)
                .increment("row_version"), Values.of("id", version)
                .and("row_version", revision));
        owned("knowledge.knowledge").update(Values.of()
                .orNull("active_version_id", null)
                .orNull("active_index_revision_id", null)
                .increment("row_version"), Values.of("id", id)
                .and("active_version_id", version));
    }

    @Override
    public void editDraft(UUID version, long revision, UUID actor, String body, byte[] hash) {
        updateWhere(Values.of("body", body)
                .and("content_hash", hash)
                .increment("row_version"), Values.of("id", version)
                .and("row_version", revision));
        owned("knowledge.knowledge_version_edits").insert(Values.of()
                .orNull("version_id", version)
                .orNull("editor_id", actor)
                .orNull("body", body)
                .orNull("content_hash", hash));
    }

    @Override
    public int classification(UUID version) {
        return jdbc.sql("select coalesce(classification_level, 3) from iam.resource_policies where resource_id = :id")
                .param("id", version).query(Integer.class).single();
    }

    @Override
    public boolean hasDocumentSource(UUID version, UUID documentVersion) {
        return jdbc.sql("""
                select exists (select 1 from knowledge.knowledge_sources where version_id = :version
                                and document_version_id = :document)
                """).param("version", version).param("document", documentVersion).query(Boolean.class).single();
    }

    @Override
    public void addRelatedSource(UUID version, UUID documentVersion, UUID document, String locator) {
        // [고유 SQL] SQL 함수로 값을 계산
        jdbc.sql("""
                insert into knowledge.knowledge_sources (version_id, document_version_id, source_locator, source_role)
                values (:version, :document, jsonb_build_object('location', cast(:locator as text)), 'RELATED')
                """).param("version", version).param("document", documentVersion).param("locator", locator).update();
    }

    @Override
    public Optional<UUID> removeRelatedSource(UUID version, UUID source) {
        // [고유 SQL] 고친 행을 돌려받음(returning)
        var document = jdbc.sql("""
                delete from knowledge.knowledge_sources s using intake.document_versions dv
                 where s.id = :source and s.version_id = :version and s.source_role = 'RELATED'
                   and dv.id = s.document_version_id
                returning dv.document_id
                """).param("source", source).param("version", version).query(UUID.class).optional();
        return document;
    }

    @Override
    public void touch(UUID version, long revision) {
        updateWhere(Values.of()
                .increment("row_version"), Values.of("id", version)
                .and("row_version", revision));
    }

    @Override
    public void createDraft(SessionContext session, UUID knowledge, UUID version, NewKnowledge input, byte[] contentHash) {
        owned("knowledge.knowledge").insert(Values.of()
                .orNull("id", knowledge)
                .orNull("organization_id", session.organizationId())
                .orNull("title", input.title())
                .orNull("owner_id", session.accountId()));
        insert(Values.of()
                .orNull("id", version)
                .orNull("knowledge_id", knowledge)
                .and("version_no", 1)
                .orNull("kind", input.kind())
                .orNull("body", input.body())
                .orNull("content_hash", contentHash)
                .orNull("created_by", session.accountId()));
    }

    @Override
    public void addSource(UUID version, NewKnowledge.Source source, SourcePolicy policy) {
        // [고유 SQL] SQL 함수로 값을 계산
        jdbc.sql("""
                insert into knowledge.knowledge_sources (version_id, document_version_id, issue_id,
                    outcome_id, source_locator, source_role)
                values (:version, :document, :case, :outcome, jsonb_build_object('location', cast(:locator as text)), :role)
                """).param("version", version).param("document", source.document()).param("case", source.issueId())
                .param("outcome", source.outcome()).param("locator", source.locator()).param("role", source.role()).update();
    }

    @Override
    public Optional<KnowledgeRevisionPublished> lockActivePublished(UUID organization, UUID knowledge, UUID version) {
        return jdbc.sql("""
                select v.id, k.id, p.owner_department_id, p.classification_level
                  from knowledge.knowledge k
                  join knowledge.knowledge_versions v on v.knowledge_id = k.id and v.id = k.active_version_id
                  join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
                 where k.organization_id = :org and k.id = :knowledge and v.id = :version and v.state = 'PUBLISHED'
                 for update of k, v
                """).param("org", organization).param("knowledge", knowledge).param("version", version)
                .query((rs, i) -> new KnowledgeRevisionPublished(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getInt(4))).optional();
    }

    @Override
    public void insertRevision(UUID knowledge, UUID published, UUID revision, UUID actor) {
        // [고유 SQL] 다른 표에서 골라 넣음(insert-select)
        jdbc.sql("""
                insert into knowledge.knowledge_versions (id, knowledge_id, version_no, kind, body, content_hash,
                    created_by, revised_from_id)
                select :revision, v.knowledge_id,
                       (select max(version_no) + 1 from knowledge.knowledge_versions where knowledge_id = :knowledge),
                       v.kind, v.body, v.content_hash, :actor, v.id
                  from knowledge.knowledge_versions v where v.id = :published
                """).param("revision", revision).param("knowledge", knowledge).param("actor", actor)
                .param("published", published).update();
        // [고유 SQL] 다른 표에서 골라 넣음(insert-select)
        jdbc.sql("""
                insert into knowledge.knowledge_sources (version_id, document_version_id, issue_id, outcome_id,
                    source_locator, source_role)
                select :revision, document_version_id, issue_id, outcome_id, source_locator, source_role
                  from knowledge.knowledge_sources where version_id = :published
                """).param("revision", revision).param("published", published).update();
    }

    @Override
    public void recordReuse(UUID knowledgeVersion, UUID issue, UUID decision, String reason, UUID actor) {
        owned("knowledge.knowledge_reuse").insert(Values.of()
                .orNull("knowledge_version_id", knowledgeVersion)
                .orNull("target_issue_id", issue)
                .orNull("target_decision_id", decision)
                .and("use_type", "APPLIED")
                .orNull("reason", reason)
                .orNull("recorded_by", actor)
                .orNull("idempotency_key", issue + "/close"));
    }

    @Override
    public void registerDraftOrigin(UUID id, UUID version) {
        registerDraftOrigin(id, version, "TEMPLATE", null);
    }

    @Override
    public void registerDraftOrigin(UUID id, UUID version, String draftedBy, UUID analysis) {
        owned("knowledge.issue_draft_origins").insert(Values.of()
                .orNull("issue_id", id)
                .orNull("version_id", version)
                .orNull("drafted_by", draftedBy)
                .orNull("ai_analysis_id", analysis));
    }

    @Override
    public void setReviewDue(UUID version, long expected, java.time.OffsetDateTime next) {
        updateWhere(Values.of("review_due_at", next)
                .increment("row_version"), Values.of("id", version)
                .and("row_version", expected));
    }

    @Override
    public void markInReview(UUID version, UUID author) {
        // [고유 SQL] 다른 표와 엮어 고침(update-from)
        jdbc.sql("""
                update knowledge.knowledge_versions set state = 'REVIEW',
                    current_submission_id = (select id from knowledge.submissions where version_id = :id
                                              order by submission_no desc limit 1),
                    submitted_by = :author, submitted_at = now(), row_version = row_version + 1
                where id = :id
                """).param("author", author).param("id", version).update();
    }

    @Override
    public void publish(UUID version) {
        // [고유 SQL] 값이 조건에 따라 달라짐(case)
        jdbc.sql("""
                update knowledge.knowledge_versions set state = 'PUBLISHED', published_at = now(),
                    review_due_at = case when expires_at is null or expires_at > now() + make_interval(days => 180)
                                         then now() + make_interval(days => 180) else expires_at end,
                    row_version = row_version + 1 where id = :id
                """).param("id", version).update();
    }

    @Override
    public void returnToDraft(UUID version) {
        updateWhere(Values.of("state", "DRAFT")
                .orNull("current_submission_id", null)
                .orNull("submitted_by", null)
                .orNull("submitted_at", null)
                .increment("row_version"), Values.of("id", version));
    }

    @Override
    public void activateIndex(UUID version, UUID revision) {
        // [고유 SQL] 다른 표와 엮어 고침(update-from)
        jdbc.sql("""
                update knowledge.knowledge k set active_version_id = v.id, active_index_revision_id = :revision
                from knowledge.knowledge_versions v where v.id = :version and k.id = v.knowledge_id
                  and (v.effective_from is null or v.effective_from <= statement_timestamp())
                  and (v.expires_at is null or v.expires_at > statement_timestamp())
                  and not exists (select 1 from knowledge.knowledge_versions current_version
                                   where current_version.id = k.active_version_id and current_version.version_no > v.version_no)
                """).param("version", version).param("revision", revision).update();
    }

    @Override
    public void deactivateIndex(UUID version) {
        owned("knowledge.knowledge").update(Values.of()
                .orNull("active_version_id", null)
                .orNull("active_index_revision_id", null), Values.of("active_version_id", version));
    }

    @Override
    public void adoptPipelineIndex(UUID organization, UUID version) {
        // [고유 SQL] 다른 표와 엮어 고침(update-from)
        jdbc.sql("""
                update knowledge.knowledge k set active_index_revision_id = i.id
                  from iam.resource_policies p, knowledge.index_revisions i
                 where k.organization_id = :org and p.resource_id = k.active_version_id
                   and i.version_id = k.active_version_id and i.pipeline_version_id = :version
                   and i.superseded_at is null and i.keyword_state = 'READY' and i.policy_revision = p.policy_revision
                                """).param("org", organization).param("version", version).update();
    }
}
