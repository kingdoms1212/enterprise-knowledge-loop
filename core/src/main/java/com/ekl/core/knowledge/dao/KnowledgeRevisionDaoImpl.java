// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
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
class KnowledgeRevisionDaoImpl extends BaseDao<KnowledgeVersionSummary> implements KnowledgeRevisionDao {
    private final JdbcClient jdbc;

    KnowledgeRevisionDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.knowledge_versions", KnowledgeVersionSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Published> lockActivePublished(UUID organization, UUID knowledge, UUID version) {
        return jdbc.sql("""
                select v.id, k.id, p.owner_department_id, p.classification_level
                  from knowledge.knowledge k
                  join knowledge.knowledge_versions v on v.knowledge_id = k.id and v.id = k.active_version_id
                  join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
                 where k.organization_id = :org and k.id = :knowledge and v.id = :version and v.state = 'PUBLISHED'
                 for update of k, v
                """).param("org", organization).param("knowledge", knowledge).param("version", version)
                .query((rs, i) -> new Published(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getInt(4))).optional();
    }

    @Override
    public Optional<UUID> openVersion(UUID knowledge) {
        return jdbc.sql("""
                select id from knowledge.knowledge_versions where knowledge_id = :id and state in ('DRAFT','REVIEW')
                """).param("id", knowledge).query(UUID.class).optional();
    }

    @Override
    public void insertRevision(UUID knowledge, UUID published, UUID revision, UUID actor) {
        jdbc.sql("""
                insert into knowledge.knowledge_versions (id, knowledge_id, version_no, kind, body, content_hash,
                    created_by, revised_from_id)
                select :revision, v.knowledge_id,
                       (select max(version_no) + 1 from knowledge.knowledge_versions where knowledge_id = :knowledge),
                       v.kind, v.body, v.content_hash, :actor, v.id
                  from knowledge.knowledge_versions v where v.id = :published
                """).param("revision", revision).param("knowledge", knowledge).param("actor", actor)
                .param("published", published).update();
        jdbc.sql("""
                insert into knowledge.knowledge_sources (version_id, document_version_id, issue_id, outcome_id,
                    source_locator, source_role)
                select :revision, document_version_id, issue_id, outcome_id, source_locator, source_role
                  from knowledge.knowledge_sources where version_id = :published
                """).param("revision", revision).param("published", published).update();
        jdbc.sql("""
                insert into iam.resource_dependencies (resource_id, depends_on_resource_id, required_action)
                select :revision, depends_on_resource_id, required_action
                  from iam.resource_dependencies where resource_id = :published
                on conflict do nothing
                """).param("revision", revision).param("published", published).update();
    }

    @Override
    public void audit(UUID organization, UUID actor, UUID published, UUID revision) {
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type, target_resource_id,
                    decision, reason_code, after_meta)
                values (:org, :actor, 'KNOWLEDGE_REVISED', 'KNOWLEDGE_VERSION', :revision, 'ALLOW', 'REVISION_DRAFT',
                    jsonb_build_object('revised_from', cast(:published as text)))
                """).param("org", organization).param("actor", actor).param("revision", revision)
                .param("published", published).update();
    }
}
