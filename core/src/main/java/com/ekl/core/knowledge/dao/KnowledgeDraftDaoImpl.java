// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 초안 출처 확인 조회만 하는 QueryDao(초안 쓰기는 KnowledgeDao)
package com.ekl.core.knowledge.dao;

import com.ekl.core.knowledge.SourcePolicy;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.framework.dao.QueryDao;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class KnowledgeDraftDaoImpl extends QueryDao implements KnowledgeDraftDao {

    KnowledgeDraftDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<SourcePolicy> lockSource(UUID organization, NewKnowledge.Source source) {
        var query = source.document() != null ? """
                select d.id, 'DOCUMENT', p.owner_department_id, p.classification_level
                from intake.document_versions v join intake.documents d on d.id = v.document_id
                join iam.resource_policies p on p.resource_id = d.id
                where v.id = :source and v.publish_state = 'PUBLISHED' and d.published_version_id = v.id
                  and d.disposed_at is null and p.organization_id = :org and p.classification_level is not null
                for share of d, v, p
                """ : """
                select c.id, 'ISSUE', p.owner_department_id, p.classification_level
                from casework.outcomes o join casework.issues c on c.id = o.issue_id
                join iam.resource_policies p on p.resource_id = c.id
                where o.id = :source and c.id = :issueId and o.state = 'VERIFIED' and c.state = 'CLOSED'
                  and p.organization_id = :org and p.classification_level is not null
                for share of c, o, p
                """;
        var statement = sql(query).param("org", organization)
                .param("source", source.document() != null ? source.document() : source.outcome());
        if (source.issueId() != null) {
            statement.param("issueId", source.issueId());
        }
        return statement.query((row, index) -> new SourcePolicy(row.getObject(1, UUID.class), row.getString(2),
                row.getObject(3, UUID.class), row.getInt(4))).optional();
    }

    @Override
    public boolean matchesRequestedPolicy(UUID version, UUID acl, String sharing) {
        return sql("""
                select id from (select resource_id as id, acl_id, sharing_scope from iam.resource_policies
                                  where resource_id = :version) p
                 where (cast(:acl as uuid) is null or p.acl_id = :acl)
                   and (cast(:sharing as text) is null or p.sharing_scope = :sharing)
                """).param("version", version).param("acl", acl).param("sharing", sharing)
                .query(UUID.class).optional().isPresent();
    }

    @Override
    public UUID initialVersion(UUID knowledge) {
        return sql("select id from knowledge.knowledge_versions where knowledge_id = :id and version_no = 1")
                .param("id", knowledge).query(UUID.class).single();
    }
}
