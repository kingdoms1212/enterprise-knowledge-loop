// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 Base 구조(AppendOnlyDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.feedback.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.AppendOnlyDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class FeedbackDaoImpl extends AppendOnlyDao<FeedbackDaoImpl.FeedbackRow> implements FeedbackDao {
    /** Feedback is written once and never changed. */
    record FeedbackRow(UUID id, UUID ragRequestId, UUID issueId, UUID authorId, String rating) {
    }
    private final JdbcClient jdbc;

    FeedbackDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("ops.feedback", FeedbackRow.class).appendOnly().organization(null).version(null));
        this.jdbc = jdbc;
    }

    @Override
    public boolean ownRequest(UUID organization, UUID request, UUID actor) {
        return jdbc.sql("""
                select exists (select 1 from ops.rag_requests
                                where id = :id and organization_id = :org and actor_id = :actor)
                """).param("id", request).param("org", organization).param("actor", actor)
                .query(Boolean.class).single();
    }

    @Override
    public Optional<UUID> existing(UUID author, Row row) {
        // Serialise concurrent submissions of the same person: the advisory key is per author and target.
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "feedback:" + author + ":" + row.targetKind() + ":" + row.ragRequestId() + ":"
                        + row.issueId() + ":" + row.knowledgeVersionId() + ":" + row.rating().equals("NEEDS_IMPROVEMENT"))
                .query((rs, index) -> true).single();
        return jdbc.sql("""
                select id from ops.feedback
                 where author_id = :author
                   and target_kind is not distinct from cast(:kind as text)
                   and rag_request_id is not distinct from cast(:request as uuid)
                   and issue_id is not distinct from cast(:issue as uuid)
                   and knowledge_version_id is not distinct from cast(:knowledge as uuid)
                   and (rating = 'NEEDS_IMPROVEMENT') = :improvement
                 order by created_at limit 1
                """).param("author", author).param("kind", row.targetKind()).param("request", row.ragRequestId())
                .param("issue", row.issueId()).param("knowledge", row.knowledgeVersionId())
                .param("improvement", "NEEDS_IMPROVEMENT".equals(row.rating()))
                .query(UUID.class).optional();
    }

    @Override
    public UUID insert(UUID author, Row row) {
        return jdbc.sql("""
                insert into ops.feedback (rag_request_id, issue_id, knowledge_version_id, author_id, rating,
                                          target_kind, reason_code, reason)
                values (cast(:request as uuid), cast(:issue as uuid), cast(:knowledge as uuid), :author, :rating,
                        cast(:kind as text), cast(:code as text), cast(:reason as text))
                returning id
                """).param("request", row.ragRequestId()).param("issue", row.issueId())
                .param("knowledge", row.knowledgeVersionId()).param("author", author).param("rating", row.rating())
                .param("kind", row.targetKind()).param("code", row.reasonCode()).param("reason", row.reason())
                .query(UUID.class).single();
    }
}
