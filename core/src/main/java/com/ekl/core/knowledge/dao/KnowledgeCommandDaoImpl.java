// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class KnowledgeCommandDaoImpl extends BaseDao<KnowledgeVersionSummary> implements KnowledgeCommandDao {
    private final JdbcClient jdbc;

    KnowledgeCommandDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.knowledge_versions", KnowledgeVersionSummary.class).secured());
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
        jdbc.sql("""
                update knowledge.knowledge_versions set state = 'RETIRED', retired_reason = 'RETIRED',
                    retire_note = :reason, row_version = row_version + 1
                 where id = :version and row_version = :revision
                """).param("version", version).param("reason", reason).param("revision", revision).update();
        jdbc.sql("""
                update knowledge.knowledge set active_version_id = null, active_index_revision_id = null,
                    row_version = row_version + 1 where id = :id and active_version_id = :version
                """).param("id", id).param("version", version).update();
    }

    @Override
    public void editDraft(UUID version, long revision, UUID actor, String body, byte[] hash) {
        jdbc.sql("""
                update knowledge.knowledge_versions set body = :body, content_hash = :hash,
                    row_version = row_version + 1 where id = :version and row_version = :revision
                """).param("version", version).param("revision", revision).param("body", body)
                .param("hash", hash).update();
        jdbc.sql("""
                insert into knowledge.knowledge_version_edits (version_id, editor_id, body, content_hash)
                values (:version, :actor, :body, :hash)
                """).param("version", version).param("actor", actor).param("body", body).param("hash", hash).update();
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
        jdbc.sql("""
                insert into knowledge.knowledge_sources (version_id, document_version_id, source_locator, source_role)
                values (:version, :document, jsonb_build_object('location', cast(:locator as text)), 'RELATED')
                """).param("version", version).param("document", documentVersion).param("locator", locator).update();
        jdbc.sql("""
                insert into iam.resource_dependencies (resource_id, depends_on_resource_id, required_action)
                values (:version, :resource, 'READ') on conflict do nothing
                """).param("version", version).param("resource", document).update();
    }

    @Override
    public boolean removeRelatedSource(UUID version, UUID source) {
        var document = jdbc.sql("""
                delete from knowledge.knowledge_sources s using intake.document_versions dv
                 where s.id = :source and s.version_id = :version and s.source_role = 'RELATED'
                   and dv.id = s.document_version_id
                returning dv.document_id
                """).param("source", source).param("version", version).query(UUID.class).optional();
        if (document.isEmpty()) return false;
        jdbc.sql("""
                delete from iam.resource_dependencies dep
                 where dep.resource_id = :version and dep.depends_on_resource_id = :document
                   and not exists (select 1 from knowledge.knowledge_sources s
                                    join intake.document_versions dv on dv.id = s.document_version_id
                                   where s.version_id = :version and dv.document_id = :document)
                """).param("version", version).param("document", document.get()).update();
        return true;
    }

    @Override
    public void touch(UUID version, long revision) {
        jdbc.sql("""
                update knowledge.knowledge_versions set row_version = row_version + 1
                 where id = :id and row_version = :revision
                """).param("id", version).param("revision", revision).update();
    }
}
