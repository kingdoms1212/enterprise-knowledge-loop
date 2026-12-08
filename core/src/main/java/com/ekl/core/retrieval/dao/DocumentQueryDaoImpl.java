// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S014] 2026-11-29 파이프라인 전환 중 이전 색인으로 검색 유지
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.retrieval.dao;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.retrieval.DevelopmentEmbedding;
import com.ekl.core.retrieval.EmbeddingModel;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Response;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import static java.nio.charset.StandardCharsets.UTF_8;

@Repository
class DocumentQueryDaoImpl implements DocumentQueryDao {
    /** Retrieval configurations recorded per request (hashes of these labels go to ops.rag_requests). */
    private static final Map<String, byte[]> CONFIGS = Map.of(
            "FTS", LocalBlobStore.sha256("content-fts-v2:simple:prefix".getBytes(UTF_8)),
            "HYBRID_RULE", LocalBlobStore.sha256("content-hybrid-v2:rrf60:coverage".getBytes(UTF_8)),
            "HYBRID_MODEL", LocalBlobStore.sha256("content-hybrid-v2:rrf60:model-rerank".getBytes(UTF_8)));
    /**
     * Search candidates. During a pipeline switch the previous pipeline's index stays searchable until the reindex
     * worker replaces the active index revision with one built by the new pipeline, so search never goes empty.
     * The same allowed-pair filter applies to both.
     */
    private static final String INDEXED = """
            select d.id as resource_id, 'DOCUMENT' as resource_type, v.id as version_id, v.version_no, d.title,
                   p.acl_id, p.policy_revision, i.id as revision_id, i.vector_state = 'READY' as vector_ready
              from intake.documents d
              join intake.document_versions v on v.id = d.published_version_id and v.publish_state = 'PUBLISHED'
              join iam.resource_policies p on p.resource_id = d.id and not p.blocked
              join knowledge.index_revisions i on i.id = d.active_index_revision_id
                 and i.document_id = d.id and i.document_version_id = v.id
              join ops.active_pipeline a on a.organization_id = p.organization_id
              left join ops.pipeline_activations pa on pa.id = a.activation_id
             where p.organization_id = :org and d.disposed_at is null and i.keyword_state = 'READY'
                and (i.pipeline_version_id = a.pipeline_version_id or i.pipeline_version_id = pa.previous_pipeline_version_id)
                and i.superseded_at is null and i.policy_revision = p.policy_revision
            union all
            select v.id, 'KNOWLEDGE_VERSION', v.id, v.version_no, k.title, p.acl_id, p.policy_revision,
                   i.id, i.vector_state = 'READY'
              from knowledge.knowledge k
              join knowledge.knowledge_versions v on v.id = k.active_version_id and v.state = 'PUBLISHED'
              join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id and not p.blocked
              join knowledge.index_revisions i on i.id = k.active_index_revision_id and i.version_id = v.id
              join ops.active_pipeline a on a.organization_id = k.organization_id
              left join ops.pipeline_activations pa on pa.id = a.activation_id
             where k.organization_id = :org and i.keyword_state = 'READY'
                and (i.pipeline_version_id = a.pipeline_version_id or i.pipeline_version_id = pa.previous_pipeline_version_id)
                and i.superseded_at is null and i.policy_revision = p.policy_revision
                and (v.effective_from is null or v.effective_from <= statement_timestamp())
                and (v.expires_at is null or v.expires_at > statement_timestamp())
            """;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    DocumentQueryDaoImpl(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<Pipeline> pipeline(UUID organization) {
        return jdbc.sql("""
                select p.pipeline_version_id, coalesce(e.revision, 0), m.id, m.embedding_dim, m.name, m.runtime, r.name
                  from ops.active_pipeline p join ops.pipeline_versions version on version.id = p.pipeline_version_id
                  left join iam.policy_epoch e on e.organization_id = p.organization_id
                  left join ops.model_versions r on r.id = version.reranker_model_id and r.role = 'RERANKER'
                     and r.runtime = :rerankRuntime
                  left join ops.model_versions m on m.id = version.embedding_model_id
                     and m.runtime in (:runtime, :modelRuntime) and m.role = 'EMBEDDING' and m.embedding_dim between 16 and 1024
                     and exists (select 1 from pg_extension where extname = 'vector')
                     and exists (select 1 from information_schema.columns where table_schema = 'knowledge'
                                 and table_name = 'chunk_embeddings' and column_name = 'embedding')
                 where p.organization_id = :org
                """).param("org", organization).param("runtime", DevelopmentEmbedding.RUNTIME)
                .param("modelRuntime", EmbeddingModel.MODEL_RUNTIME).param("rerankRuntime", EmbeddingModel.RERANK_RUNTIME)
                .query((row, index) -> {
                    var model = row.getObject(3, UUID.class);
                    return new Pipeline(row.getObject(1, UUID.class), row.getLong(2), model == null ? null
                            : new EmbeddingModel(model, row.getString(5), row.getString(6), row.getInt(4)), row.getString(7));
                }).optional();
    }

    @Override
    public List<UUID> indexed(UUID organization, String type) {
        return jdbc.sql("select resource_id from (" + INDEXED + ") indexed where resource_type = :type")
                .param("org", organization).param("type", type).query(UUID.class).list();
    }

    @Override
    public List<Hit> search(UUID organization, List<ResourceSearchScope> scopes, String keywords,
                            Pipeline pipeline, String vector, int limit) {
        var allowed = json.writeValueAsString(scopes.stream().map(scope -> Map.of("resource_id", scope.resourceId(),
                "acl_id", scope.aclId(), "revision", scope.policyRevision())).toList());
        var vectorRank = vector == null ? "select null::uuid as id, null::bigint as position where false" : """
                select scored.id, row_number() over (order by scored.distance, scored.id) as position
                  from (
                    select c.id, e.embedding <=> cast(:vector as vector) as distance
                      from eligible i join knowledge.chunks c on c.index_revision_id = i.revision_id and c.acl_id = i.acl_id
                      join knowledge.chunk_embeddings e on e.chunk_id = c.id and e.embedding_model_version_id = :model
                         and e.dims = :dimensions
                     where i.vector_ready
                       and e.embedding <=> cast(:vector as vector) < 1.0
                     order by distance, c.id limit 20
                  ) scored
                """;
        var sql = """
                with allowed as (
                    select * from jsonb_to_recordset(cast(:allowed as jsonb))
                        as a(resource_id uuid, acl_id uuid, revision bigint)
                ), eligible as (
                    select i.* from (
                """ + INDEXED + """
                    ) i join allowed a on a.resource_id = i.resource_id and a.acl_id = i.acl_id
                        and a.revision = i.policy_revision
                ), keyword_rank as (
                    select c.id, row_number() over (order by ts_rank(c.search_tsv, term.q) desc, c.id) as position
                      from eligible i join knowledge.chunks c on c.index_revision_id = i.revision_id and c.acl_id = i.acl_id
                      cross join to_tsquery('simple', cast(:keywords as text)) as term(q)
                     where c.search_tsv @@ term.q order by position limit 20
                ), vector_rank as (
                """ + vectorRank + """
                ), fused as (
                    select coalesce(k.id, v.id) as id,
                           coalesce(1.0 / (60 + k.position), 0) + coalesce(1.0 / (60 + v.position), 0) as score
                      from keyword_rank k full join vector_rank v on v.id = k.id
                )
                select c.id, i.revision_id, i.resource_id, i.resource_type, i.version_id, i.acl_id,
                       i.policy_revision, i.version_no, i.title, (c.source_locator ->> 'page')::integer,
                       (c.source_locator ->> 'paragraph')::integer, c.text, f.score, i.vector_ready
                  from fused f join knowledge.chunks c on c.id = f.id
                  join eligible i on i.revision_id = c.index_revision_id and i.acl_id = c.acl_id
                 order by f.score desc, c.id limit :limit
                """;
        var statement = jdbc.sql(sql).param("allowed", allowed).param("keywords", keywords).param("org", organization)
                .param("limit", limit);
        if (vector != null) statement = statement.param("vector", vector).param("dimensions", pipeline.model().dimensions())
                .param("model", pipeline.model().id());
        return statement.query((row, index) -> new Hit(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                row.getObject(3, UUID.class), row.getString(4), row.getObject(5, UUID.class), row.getObject(6, UUID.class),
                row.getLong(7), row.getInt(8), row.getString(9), row.getObject(10, Integer.class),
                row.getObject(11, Integer.class), row.getString(12), row.getFloat(13), row.getBoolean(14))).list();
    }

    @Override
    public boolean isCurrent(UUID organization, Hit hit) {
        return jdbc.sql("select exists (select 1 from (" + INDEXED + ") indexed " + """
                join knowledge.chunks c on c.index_revision_id = indexed.revision_id and c.acl_id = indexed.acl_id
                where indexed.resource_id = :resource and indexed.version_id = :version and indexed.revision_id = :revision
                  and c.id = :chunk and indexed.acl_id = :acl and indexed.policy_revision = :policy)
                """).param("org", organization).param("resource", hit.resource()).param("version", hit.version())
                .param("revision", hit.revision()).param("chunk", hit.chunk()).param("acl", hit.acl())
                .param("policy", hit.policyRevision()).query(Boolean.class).single();
    }

    @Override
    public void record(SessionContext session, Pipeline pipeline, UUID issueId, byte[] questionHash, int latency,
                       Response response, String auditReason, String retrievalConfig, List<Hit> retrieved,
                       Map<String, Hit> context) {
        jdbc.sql("""
                insert into ops.rag_requests (id, organization_id, actor_id, issue_id, policy_epoch,
                    pipeline_version_id, status, question_hash, latency_ms, retrieval_config_hash, outcome_reason)
                values (:id, :org, :actor, :issueId, :epoch, :pipeline, :status, :hash, :latency, :config, :reason)
                """).param("id", response.requestId()).param("org", session.organizationId())
                .param("actor", session.accountId()).param("issueId", issueId).param("epoch", pipeline.epoch())
                .param("pipeline", pipeline.id()).param("status", response.status()).param("hash", questionHash)
                .param("latency", latency).param("config", CONFIGS.get(retrievalConfig)).param("reason", auditReason).update();
        int rank = 0;
        for (var hit : retrieved) {
            source(response.requestId(), "RETRIEVED", ++rank, hit, null);
        }
        rank = 0;
        var acls = new HashSet<UUID>();
        for (var entry : context.entrySet()) {
            source(response.requestId(), "CONTEXT", ++rank, entry.getValue(), entry.getKey());
            acls.add(entry.getValue().acl());
        }
        rank = 0;
        for (var citation : response.sources()) {
            source(response.requestId(), "CITED", ++rank, context.get(citation.citationKey()), citation.citationKey());
        }
        for (var acl : acls) {
            jdbc.sql("insert into ops.rag_request_acls (rag_request_id, acl_id) values (:id, :acl)")
                    .param("id", response.requestId()).param("acl", acl).update();
        }
    }

    private void source(UUID request, String stage, int rank, Hit hit, String key) {
        jdbc.sql("""
                insert into ops.rag_request_sources (request_id, stage, chunk_id, index_revision_id, rank, score, citation_key)
                values (:id, :stage, :chunk, :revision, :rank, :score, :key)
                """).param("id", request).param("stage", stage).param("chunk", hit.chunk())
                .param("revision", hit.revision()).param("rank", rank).param("score", hit.rank()).param("key", key).update();
    }
}
