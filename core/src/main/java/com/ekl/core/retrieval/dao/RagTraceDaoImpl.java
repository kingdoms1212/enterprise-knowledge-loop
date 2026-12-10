// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
package com.ekl.core.retrieval.dao;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.retrieval.RagTrace;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class RagTraceDaoImpl implements RagTraceDao {
    private static final String SUMMARY = """
            select r.id, r.created_at, u.display_name, r.status, r.outcome_reason, r.retrieval_config, r.latency_ms,
                   (select count(*) from ops.rag_request_sources s where s.request_id = r.id and s.stage = 'RETRIEVED'),
                   (select count(*) from ops.rag_request_sources s where s.request_id = r.id and s.stage = 'RERANKED'),
                   (select count(*) from ops.rag_request_sources s where s.request_id = r.id and s.stage = 'CONTEXT'),
                   (select count(*) from ops.rag_request_sources s where s.request_id = r.id and s.stage = 'CITED')
              from ops.rag_requests r join iam.users u on u.id = r.actor_id
            """;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    RagTraceDaoImpl(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private static RagTrace.Summary summary(java.sql.ResultSet row) throws java.sql.SQLException {
        return new RagTrace.Summary(row.getObject(1, UUID.class), row.getObject(2, OffsetDateTime.class), row.getString(3),
                row.getString(4), row.getString(5), row.getString(6), row.getObject(7, Integer.class), row.getInt(8),
                row.getInt(9), row.getInt(10), row.getInt(11));
    }

    @Override
    public List<RagTrace.Summary> recent(UUID organization, String status, int limit) {
        return jdbc.sql(SUMMARY + """
                 where r.organization_id = :org and (cast(:status as text) is null or r.status = :status)
                 order by r.created_at desc, r.id limit :limit
                """).param("org", organization).param("status", status).param("limit", limit)
                .query((row, i) -> summary(row)).list();
    }

    @Override
    public Optional<RagTrace.Detail> find(UUID organization, UUID id) {
        return jdbc.sql("""
                select s.*, p.code, r.policy_epoch, r.filter_acl_count, r.stage_ms::text, r.generation_mode, r.flags,
                       (r.token_usage ->> 'input_tokens')::integer, (r.token_usage ->> 'output_tokens')::integer
                  from (""" + SUMMARY + """
                 where r.organization_id = :org and r.id = :id) s
                  join ops.rag_requests r on r.id = s.id
                  join ops.pipeline_versions p on p.id = r.pipeline_version_id
                """).param("org", organization).param("id", id).query((row, i) -> {
                    var flags = row.getArray(17);
                    Map<String, Integer> stages = row.getString(15) == null ? Map.of()
                            : json.readValue(row.getString(15), new TypeReference<LinkedHashMap<String, Integer>>() {});
                    return new RagTrace.Detail(summary(row), row.getString(12), row.getLong(13),
                            row.getObject(14, Integer.class), stages, row.getString(16),
                            flags == null ? List.of() : Arrays.asList((String[]) flags.getArray()),
                            row.getObject(18, Integer.class), row.getObject(19, Integer.class), List.of());
                }).optional();
    }

    @Override
    public List<RagTrace.StoredSource> sources(UUID request) {
        // The resource of a chunk is the document or the knowledge version its index revision was built from.
        return jdbc.sql("""
                select s.stage, s.rank, s.score, s.keyword_rank, s.vector_rank, s.citation_key, c.id,
                       coalesce(i.document_id, i.version_id),
                       case when i.document_id is not null then 'DOCUMENT' else 'KNOWLEDGE_VERSION' end,
                       coalesce(d.title, k.title), coalesce(dv.version_no, kv.version_no), c.text, s.graph_hops
                  from ops.rag_request_sources s
                  join knowledge.chunks c on c.id = s.chunk_id
                  join knowledge.index_revisions i on i.id = s.index_revision_id
                  left join intake.documents d on d.id = i.document_id
                  left join intake.document_versions dv on dv.id = i.document_version_id
                  left join knowledge.knowledge_versions kv on kv.id = i.version_id
                  left join knowledge.knowledge k on k.id = kv.knowledge_id
                 where s.request_id = :id
                 order by array_position(array['RETRIEVED','RERANKED','CONTEXT','CITED'], s.stage), s.rank
                """).param("id", request).query((row, i) -> new RagTrace.StoredSource(row.getString(1), row.getInt(2),
                        row.getObject(3) == null ? null : row.getFloat(3), row.getObject(4, Integer.class),
                        row.getObject(5, Integer.class), row.getString(6), row.getObject(7, UUID.class),
                        row.getObject(8, UUID.class), row.getString(9), row.getString(10),
                        row.getObject(11, Integer.class), row.getString(12), row.getObject(13, Integer.class))).list();
    }

    @Override
    public void audit(UUID organization, UUID actor, UUID request) {
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type, target_resource_id,
                    decision, request_id)
                values (:org, :actor, 'RAG_TRACE_VIEW', 'RAG_REQUEST', :request, 'ALLOW', :request)
                """).param("org", organization).param("actor", actor).param("request", request).update();
    }
}
