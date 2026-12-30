// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao): 권한 조건은 판정 결과(ReadScope)가 붙임
// [S091] 2026-12-30 표 소유: DocumentCommandDao를 합쳐 문서·문서 판 표의 유일한 쓰기 DAO로
package com.ekl.common.document.dao;

import com.ekl.common.document.LockedDocument;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentRow;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.ReadScope;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DocumentDaoImpl extends BaseDao<DocumentRow> implements DocumentDao {
    private final JdbcClient jdbc;

    DocumentDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("intake.documents", DocumentRow.class).secured().liveWhenNull("disposed_at")
                .owns("intake.document_versions"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<DocumentSummary> findSummary(ReadScope scope) {
        var condition = scope.condition("d.id");
        var parameters = new HashMap<String, Object>(condition.parameters());
        parameters.put("resourceId", scope.resourceId());
        return queryOne("""
                select d.id, d.title, d.owner_department_id, d.folder_id,
                       v.id as version_id, v.version_no, v.parse_status, d.row_version
                  from intake.documents d
                  left join intake.document_versions v on v.id = d.current_version_id
                 where d.id = :resourceId and d.disposed_at is null and """ + condition.sql(), parameters,
                (row, index) -> new DocumentSummary(
                        row.getObject("id", UUID.class),
                        row.getString("title"),
                        row.getObject("owner_department_id", UUID.class),
                        row.getObject("folder_id", UUID.class),
                        row.getObject("version_id", UUID.class),
                        row.getObject("version_no", Integer.class),
                        row.getString("parse_status"),
                        row.getLong("row_version")));
    }

    @Override
    public List<DocumentVersionSummary> findVersions(ReadScope scope) {
        var condition = scope.condition("d.id");
        var parameters = new HashMap<String, Object>(condition.parameters());
        parameters.put("resourceId", scope.resourceId());
        return queryList("""
                select v.id, v.version_no, v.parse_status, v.publish_state, v.created_at
                  from intake.document_versions v
                  join intake.documents d on d.id = v.document_id and d.disposed_at is null
                 where d.id = :resourceId and """ + condition.sql() + """

                 order by v.version_no desc
                """, parameters, (row, index) -> new DocumentVersionSummary(row.getObject("id", UUID.class),
                row.getInt("version_no"), row.getString("parse_status"), row.getString("publish_state"),
                row.getObject("created_at", OffsetDateTime.class)));
    }

    @Override
    public Optional<LockedDocument> lock(UUID organization, UUID id) {
        return jdbc.sql("""
                select d.owner_department_id, r.owner_id, d.row_version
                  from intake.documents d join iam.secured_resources r on r.id = d.id
                  join iam.resource_policies p on p.resource_id = d.id
                 where r.organization_id = :org and d.id = :id and d.disposed_at is null
                 for update of d, p
                """).param("org", organization).param("id", id)
                .query((row, index) -> new LockedDocument(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getLong(3))).optional();
    }

    @Override
    public void create(UUID id, UUID department, UUID folder, String title) {
        jdbc.sql("""
                insert into intake.documents (id, title, owner_department_id, folder_id)
                values (:id, :title, :dept, :folder)
                """).param("id", id).param("title", title).param("dept", department).param("folder", folder).update();
    }

    @Override
    public void addVersion(UUID id, UUID version, String blob, byte[] hash, String mime, UUID actor) {
        jdbc.sql("""
                insert into intake.document_versions (id, document_id, version_no, blob_key, sha256, mime, created_by)
                values (:version, :id,
                    (select coalesce(max(version_no), 0) + 1 from intake.document_versions where document_id = :id),
                    :blob, :hash, :mime, :actor)
                """).param("version", version).param("id", id).param("blob", blob)
                .param("hash", hash).param("mime", mime).param("actor", actor).update();
    }

    @Override
    public void replaceCurrent(UUID id, UUID version, long revision) {
        jdbc.sql("""
                update intake.documents set current_version_id = :version, row_version = row_version + 1
                where id = :id and row_version = :revision
                """).param("id", id).param("version", version).param("revision", revision).update();
    }

    @Override
    public boolean publishable(UUID id, UUID version) {
        return jdbc.sql("""
                select id from intake.document_versions where document_id = :id and id = :version
                 and parse_status = 'PARSED' and publish_state = 'DRAFT' for update
                """).param("id", id).param("version", version).query(UUID.class).optional().isPresent();
    }

    @Override
    public void publish(UUID id, UUID version, UUID actor, long revision) {
        retirePublishedVersion(id);
        jdbc.sql("""
                update intake.document_versions set publish_state = 'PUBLISHED', published_by = :actor, published_at = now()
                where id = :version and document_id = :id
                """).param("id", id).param("version", version).param("actor", actor).update();
        jdbc.sql("""
                update intake.documents set published_version_id = :version, active_index_revision_id = null,
                    row_version = row_version + 1 where id = :id and row_version = :revision
                """).param("id", id).param("version", version).param("revision", revision).update();
    }

    @Override
    public boolean unpublish(UUID id, UUID version, long revision) {
        int updated = jdbc.sql("""
                update intake.documents set published_version_id = null, active_index_revision_id = null,
                    row_version = row_version + 1
                 where id = :id and published_version_id = :version and row_version = :revision
                """).param("id", id).param("version", version).param("revision", revision).update();
        if (updated == 0) {
            return false;
        }
        retirePublishedVersion(id);
        return true;
    }

    @Override
    public void retire(UUID id, UUID actor, String reason, long revision) {
        retirePublishedVersion(id);
        jdbc.sql("""
                update intake.documents set published_version_id = null, active_index_revision_id = null,
                    disposed_at = now(), disposed_by = :actor, disposal_reason = :reason, row_version = row_version + 1
                where id = :id and row_version = :revision
                """).param("id", id).param("actor", actor).param("reason", reason).param("revision", revision).update();
    }

    /** A failed parse of the current version waits for the parser again. */
    @Override
    public boolean resetFailedParse(UUID document, UUID version) {
        return jdbc.sql("""
                update intake.document_versions v set parse_status = 'PENDING', parse_result = null
                  from intake.documents d where d.id = :resource and d.current_version_id = :version
                   and d.disposed_at is null and v.id = d.current_version_id and v.parse_status = 'FAILED'
                """).param("resource", document).param("version", version).update() == 1;
    }

    private void retirePublishedVersion(UUID id) {
        jdbc.sql("""
                update intake.document_versions set publish_state = 'RETIRED'
                where document_id = :id and publish_state = 'PUBLISHED'
                """).param("id", id).update();
    }

    @Override
    public void move(UUID id, UUID folder) {
        jdbc.sql("update intake.documents set folder_id = :parent, row_version = row_version + 1 where id = :id")
                .param("parent", folder).param("id", id).update();
    }

    @Override
    public void transferBySuccession(UUID event, UUID successor) {
        jdbc.sql("""
                update intake.documents d set owner_department_id = :successor, row_version = row_version + 1
                from iam.succession_items item where item.event_id = :event and item.resource_id = d.id and item.state = 'RESOLVED'
                """).param("successor", successor).param("event", event).update();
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
    public boolean decideCategory(UUID document, String category, String expected, String overrideReason, UUID actor) {
        return jdbc.sql("""
                update intake.documents
                   set category = :category, category_decided_by = :actor, category_decided_at = now(),
                       category_override_reason = :reason
                 where id = :id and disposed_at is null and category is not distinct from :expected
                """).param("id", document).param("category", category).param("actor", actor)
                .param("reason", overrideReason).param("expected", expected).update() == 1;
    }

    @Override
    public void recordParse(UUID document, UUID version, String status, String result) {
        var active = jdbc.sql("""
                select id from intake.documents where id = :document and disposed_at is null for update
                """).param("document", document).query(UUID.class).optional();
        if (active.isPresent()) {
            jdbc.sql("""
                    update intake.document_versions set parse_status = :status, parse_result = cast(:result as jsonb)
                    where id = :version and document_id = :document and parse_status = 'PENDING'
                    """).param("status", status).param("result", result).param("version", version)
                    .param("document", document).update();
        }
    }

    @Override
    public void activateIndex(UUID document, UUID version, UUID revision) {
        jdbc.sql("""
                update intake.documents set active_index_revision_id = :revision
                where id = :document and published_version_id = :version
                """).param("revision", revision).param("document", document).param("version", version).update();
    }

    @Override
    public void adoptPipelineIndex(UUID organization, UUID version) {
        jdbc.sql("""
                update intake.documents d set active_index_revision_id = i.id
                  from iam.secured_resources r, iam.resource_policies p, knowledge.index_revisions i
                 where r.id = d.id and r.organization_id = :org and p.resource_id = d.id and d.disposed_at is null
                   and i.document_id = d.id and i.document_version_id = d.published_version_id
                   and i.pipeline_version_id = :version and i.superseded_at is null and i.keyword_state = 'READY'
                   and i.policy_revision = p.policy_revision
                                """).param("org", organization).param("version", version).update();
    }
}
