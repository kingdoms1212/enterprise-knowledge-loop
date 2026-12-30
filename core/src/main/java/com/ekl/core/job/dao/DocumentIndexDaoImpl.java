// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.job.dao;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.Chunk;
import com.ekl.core.job.DocumentIndexJob.Source;
import com.ekl.core.job.DocumentOutboxJob;
import com.ekl.core.job.DocumentIndexJob.PendingTokens;
import com.ekl.core.job.DocumentIndexJob.PendingVectors;
import com.ekl.core.retrieval.DevelopmentEmbedding;
import com.ekl.core.retrieval.EmbeddingModel;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class DocumentIndexDaoImpl extends BaseDao<DocumentIndexDaoImpl.RevisionRow> implements DocumentIndexDao {
    /** An index revision (system table: no organization column, no row version). */
    record RevisionRow(UUID id, UUID versionId, UUID documentId, String vectorState, String keywordState, Boolean ready) {
    }
    private final JdbcClient jdbc;
    private final JsonMapper json;

    DocumentIndexDaoImpl(JdbcClient jdbc, JsonMapper json) {
        super(jdbc, Table.of("knowledge.index_revisions", RevisionRow.class).open().organization(null).version(null));
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<UUID> organization(UUID document) {
        return organization(document, "DOCUMENT");
    }

    @Override
    public Optional<UUID> knowledgeOrganization(UUID version) {
        return organization(version, "KNOWLEDGE_VERSION");
    }

    private Optional<UUID> organization(UUID id, String type) {
        return jdbc.sql("select organization_id from iam.secured_resources where id = :id and resource_type = :type")
                .param("id", id).param("type", type).query(UUID.class).optional();
    }

    @Override
    public Optional<Source> publishedSource(DocumentOutboxJob job) {
        return querySource(job, """
                select p.organization_id, v.id, p.acl_id, p.policy_revision, coalesce(e.revision, 0),
                       p.effective_policy_hash, a.pipeline_version_id, v.parse_result::text
                from intake.documents d
                join intake.document_versions v on v.id = d.published_version_id
                join iam.resource_policies p on p.resource_id = d.id
                left join iam.policy_epoch e on e.organization_id = p.organization_id
                left join ops.active_pipeline a on a.organization_id = p.organization_id
                where d.id = :resource and v.id = :version and d.disposed_at is null
                  and v.publish_state = 'PUBLISHED' and v.parse_status = 'PARSED' and not p.blocked
                for update of d, p
                """);
    }

    @Override
    public Optional<Source> publishedKnowledgeSource(DocumentOutboxJob job) {
        return querySource(job, """
                select p.organization_id, v.id, p.acl_id, p.policy_revision, coalesce(e.revision, 0),
                       p.effective_policy_hash, a.pipeline_version_id,
                       (select jsonb_agg(jsonb_build_object('text', fragment, 'paragraph', pos) order by pos)::text
                         from unnest(string_to_array(v.body, chr(10))) with ordinality as line(fragment, pos)
                         where btrim(fragment) <> '')
                from knowledge.knowledge_versions v
                join knowledge.knowledge k on k.id = v.knowledge_id
                join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
                left join iam.policy_epoch e on e.organization_id = p.organization_id
                left join ops.active_pipeline a on a.organization_id = p.organization_id
                where v.id = :resource and v.id = :version and v.state = 'PUBLISHED' and not p.blocked
                for update of k, v, p
                """);
    }

    private Optional<Source> querySource(DocumentOutboxJob job, String sql) {
        return jdbc.sql(sql).param("resource", job.document()).param("version", job.version())
                .query((row, index) -> new Source(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getObject(3, UUID.class), row.getLong(4), row.getLong(5), row.getBytes(6),
                        row.getObject(7, UUID.class), row.getString(8))).optional();
    }

    @Override
    public UUID createRevision(UUID resource, Source source, boolean knowledge) {
        var sql = knowledge ? """
                insert into knowledge.index_revisions
                    (source_kind, version_id, pipeline_version_id, policy_revision, effective_policy_hash, security_metadata)
                values ('KNOWLEDGE_VERSION', :version, :pipeline, :policy, :hash,
                        jsonb_build_object('acl_id', cast(:acl as uuid)))
                on conflict (version_id, pipeline_version_id, policy_revision)
                do update set superseded_at = null
                returning id
                """ : """
                insert into knowledge.index_revisions
                    (source_kind, document_id, document_version_id, pipeline_version_id,
                     policy_revision, effective_policy_hash, security_metadata)
                values ('DOCUMENT_VERSION', :resource, :version, :pipeline, :policy, :hash,
                        jsonb_build_object('acl_id', cast(:acl as uuid)))
                on conflict (document_version_id, pipeline_version_id, policy_revision)
                do update set superseded_at = null
                returning id
                """;
        return jdbc.sql(sql).param("resource", resource).param("version", source.version())
                .param("pipeline", source.pipeline()).param("policy", source.revision()).param("hash", source.policyHash())
                .param("acl", source.acl()).query(UUID.class).single();
    }

    @Override
    public void writeKeywordIndex(DocumentOutboxJob job, Source source, UUID revision, List<Chunk> chunks, boolean knowledge,
                                  boolean publish) {
        var run = jdbc.sql("""
                insert into ops.pipeline_runs
                     (pipeline_version_id, source_kind, source_id, policy_revision, idempotency_key,
                      outbox_event_id, job_id, state, started_at, finished_at)
                values (:pipeline, :kind, :version, :policy, :key,
                        :event, :event, 'SUCCEEDED', now(), now())
                on conflict (idempotency_key) do update set state = 'SUCCEEDED', finished_at = now()
                returning id
                """).param("pipeline", source.pipeline()).param("version", source.version()).param("policy", source.revision())
                .param("kind", knowledge ? "KNOWLEDGE_VERSION" : "DOCUMENT_VERSION")
                .param("key", (publish ? "content-index:" : "candidate-index:") + source.pipeline() + ":" + job.id())
                .param("event", job.id()).query(UUID.class).single();
        // [S063] A Kiwi pipeline leaves search_tokens empty: KeywordTokenScheduler fills them outside this transaction
        // and only then marks the keyword index READY, so the revision is not searched with untokenized text.
        boolean kiwi = jdbc.sql("select chunk_config ->> 'keyword' = 'kiwi' from ops.pipeline_versions where id = :pipeline")
                .param("pipeline", source.pipeline()).query(Boolean.class).optional().orElse(null) == Boolean.TRUE;
        jdbc.sql("""
                insert into knowledge.chunks
                    (id, index_revision_id, ordinal, text, text_hash, source_locator,
                     pipeline_run_id, acl_id, policy_epoch, search_tokens)
                select c.id, :revision, c.ordinal, c.text, sha256(convert_to(c.text, 'UTF8')),
                       c.locator, :run, :acl, :epoch, case when :kiwi then null else c.text end
                from jsonb_to_recordset(cast(:chunks as jsonb)) as c(id uuid, ordinal int, text text, locator jsonb)
                on conflict (index_revision_id, ordinal) do nothing
                """).param("chunks", json.writeValueAsString(chunks)).param("revision", revision)
                .param("run", run).param("acl", source.acl()).param("epoch", source.epoch()).param("kiwi", kiwi).update();
        boolean vectorReady = writeVectors(source.pipeline(), chunks);
        jdbc.sql("""
                update knowledge.index_revisions set keyword_state = :keyword, vector_state = :vector, chunk_count = :count
                 where id = :revision
                """).param("revision", revision).param("count", chunks.size()).param("keyword", kiwi ? "WRITING" : "READY")
                .param("vector", vectorReady ? "READY" : "PENDING").update();
        if (!publish) supersedeOlderCandidates(revision, source.pipeline(), knowledge ? null : job.document(), source.version());
        else if (knowledge) publishKnowledge(source.version(), revision);
        else publishDocument(job.document(), source.version(), revision);
    }

    /**
     * A candidate revision replaces older candidate revisions of the same pipeline for the same resource (an older
     * version or policy revision). Revisions that are active for search are never touched here.
     */
    private void supersedeOlderCandidates(UUID revision, UUID pipeline, UUID document, UUID version) {
        jdbc.sql("""
                update knowledge.index_revisions i set superseded_at = now()
                 where i.pipeline_version_id = :pipeline and i.id <> :revision and i.superseded_at is null
                   and (i.document_id = cast(:document as uuid) or i.version_id = :version)
                   and not exists (select 1 from intake.documents d where d.active_index_revision_id = i.id)
                   and not exists (select 1 from knowledge.knowledge k where k.active_index_revision_id = i.id)
                """).param("pipeline", pipeline).param("revision", revision).param("document", document)
                .param("version", version).update();
    }

    @Override
    public Optional<UUID> activePipeline(UUID organization) {
        return jdbc.sql("select pipeline_version_id from ops.active_pipeline where organization_id = :org")
                .param("org", organization).query(UUID.class).optional();
    }

    /** The embedding model of a pipeline version, when pgvector is installed and the runtime is known. */
    private Optional<EmbeddingModel> embeddingModel(UUID pipeline) {
        return jdbc.sql("""
                select m.id, m.name, m.runtime, m.embedding_dim from ops.pipeline_versions p
                 join ops.model_versions m on m.id = p.embedding_model_id and m.role = 'EMBEDDING'
                 where p.id = :pipeline and m.runtime in (:runtime, :modelRuntime) and m.embedding_dim between 16 and 1024
                   and exists (select 1 from pg_extension where extname = 'vector')
                   and exists (select 1 from information_schema.columns where table_schema = 'knowledge'
                               and table_name = 'chunk_embeddings' and column_name = 'embedding')
                """).param("pipeline", pipeline).param("runtime", DevelopmentEmbedding.RUNTIME)
                .param("modelRuntime", EmbeddingModel.MODEL_RUNTIME)
                .query((row, i) -> new EmbeddingModel(row.getObject(1, UUID.class), row.getString(2), row.getString(3),
                        row.getInt(4))).optional();
    }

    /**
     * Development hash vectors are cheap and written in the same transaction. Model vectors are not: the index
     * transaction holds the organization lock, so the revision stays vector PENDING (keyword search works at once)
     * and the vector backfill job embeds it later without holding any lock.
     */
    private boolean writeVectors(UUID pipeline, List<Chunk> chunks) {
        var model = embeddingModel(pipeline).filter(EmbeddingModel::local);
        if (model.isEmpty()) return false;
        var selected = model.get();
        var vectors = new LinkedHashMap<UUID, String>();
        for (var chunk : chunks) {
            var vector = DevelopmentEmbedding.vector(chunk.text(), selected.dimensions());
            if (vector == null) return false;
            vectors.put(chunk.id(), vector);
        }
        insertVectors(selected, vectors);
        return true;
    }

    private void insertVectors(EmbeddingModel selected, Map<UUID, String> vectors) {
        jdbc.sql("""
                insert into knowledge.chunk_embeddings (chunk_id, embedding_model_version_id, dims, embedding)
                select cast(entry.key as uuid), :model, :dimensions, cast(entry.value as vector)
                 from jsonb_each_text(cast(:rows as jsonb)) as entry
                on conflict (chunk_id, embedding_model_version_id) do nothing
                """).param("model", selected.id()).param("dimensions", selected.dimensions())
                .param("rows", json.writeValueAsString(vectors)).update();
    }

    @Override
    public Optional<PendingVectors> nextPendingVectors(List<UUID> skipped) {
        // Only revisions still in use and built for a model that runs outside Core; oldest first.
        var revision = jdbc.sql("""
                select i.id, i.pipeline_version_id from knowledge.index_revisions i
                  join ops.pipeline_versions p on p.id = i.pipeline_version_id
                  join ops.model_versions m on m.id = p.embedding_model_id
                 where i.vector_state = 'PENDING' and i.keyword_state = 'READY' and i.superseded_at is null
                   and m.runtime = :modelRuntime and not (i.id = any(cast(:skipped as uuid[])))
                 order by i.created_at, i.id limit 1
                """).param("modelRuntime", EmbeddingModel.MODEL_RUNTIME).param("skipped", skipped.toArray(UUID[]::new))
                .query((row, i) -> new UUID[] {row.getObject(1, UUID.class), row.getObject(2, UUID.class)}).optional();
        if (revision.isEmpty()) return Optional.empty();
        var model = embeddingModel(revision.get()[1]);
        if (model.isEmpty()) return Optional.empty();
        var chunks = jdbc.sql("""
                select id, ordinal, text from knowledge.chunks where index_revision_id = :revision order by ordinal
                """).param("revision", revision.get()[0])
                .query((row, i) -> new Chunk(row.getObject(1, UUID.class), row.getInt(2), row.getString(3), Map.of()))
                .list();
        return Optional.of(new PendingVectors(revision.get()[0], model.get(), chunks));
    }

    @Override
    public Optional<PendingTokens> nextPendingTokens(List<UUID> skipped) {
        var revision = jdbc.sql("""
                select i.id from knowledge.index_revisions i
                 where i.keyword_state = 'WRITING' and i.superseded_at is null
                   and not (i.id = any(cast(:skipped as uuid[])))
                 order by i.created_at, i.id limit 1
                """).param("skipped", skipped.toArray(UUID[]::new)).query(UUID.class).optional();
        if (revision.isEmpty()) return Optional.empty();
        var chunks = jdbc.sql("""
                select id, ordinal, text from knowledge.chunks where index_revision_id = :revision order by ordinal
                """).param("revision", revision.get())
                .query((row, i) -> new Chunk(row.getObject(1, UUID.class), row.getInt(2), row.getString(3), Map.of()))
                .list();
        return Optional.of(new PendingTokens(revision.get(), chunks));
    }

    @Override
    public boolean completeTokens(PendingTokens pending, Map<UUID, String> tokens) {
        // Same guard as vectors: a revision superseded while Kiwi ran keeps its state and is not searched.
        var updated = jdbc.sql("""
                update knowledge.index_revisions set keyword_state = 'READY'
                 where id = :revision and keyword_state = 'WRITING' and superseded_at is null
                """).param("revision", pending.revision()).update();
        if (updated == 1) {
            jdbc.sql("""
                    update knowledge.chunks c set search_tokens = entry.value
                      from jsonb_each_text(cast(:rows as jsonb)) as entry
                     where c.index_revision_id = :revision and c.id = cast(entry.key as uuid)
                    """).param("revision", pending.revision()).param("rows", json.writeValueAsString(tokens)).update();
        }
        return updated == 1;
    }

    @Override
    public boolean completeVectors(PendingVectors pending, Map<UUID, String> vectors) {
        // A revision superseded while the model was running keeps its state; its chunks are no longer searched.
        var updated = jdbc.sql("""
                update knowledge.index_revisions set vector_state = 'READY'
                 where id = :revision and vector_state = 'PENDING' and superseded_at is null
                """).param("revision", pending.revision()).update();
        if (updated == 1) insertVectors(pending.model(), vectors);
        return updated == 1;
    }

    private void publishDocument(UUID document, UUID version, UUID revision) {
        jdbc.sql("""
                update intake.documents set active_index_revision_id = :revision
                where id = :document and published_version_id = :version
                """).param("revision", revision).param("document", document).param("version", version).update();
        supersedeInactive(document);
    }

    private void publishKnowledge(UUID version, UUID revision) {
        jdbc.sql("""
                update knowledge.knowledge k set active_version_id = v.id, active_index_revision_id = :revision
                from knowledge.knowledge_versions v where v.id = :version and k.id = v.knowledge_id
                  and (v.effective_from is null or v.effective_from <= statement_timestamp())
                  and (v.expires_at is null or v.expires_at > statement_timestamp())
                  and not exists (select 1 from knowledge.knowledge_versions current_version
                                   where current_version.id = k.active_version_id and current_version.version_no > v.version_no)
                """).param("version", version).param("revision", revision).update();
        jdbc.sql("""
                update knowledge.index_revisions i set superseded_at = now()
                  from knowledge.knowledge_versions v join knowledge.knowledge k on k.id = v.knowledge_id
                  where v.id = :version and i.version_id = v.id and i.superseded_at is null
                    and i.id is distinct from k.active_index_revision_id
                    and i.pipeline_version_id = (select a.pipeline_version_id from ops.active_pipeline a
                                                  where a.organization_id = k.organization_id)
                """).param("version", version).update();
    }

    @Override
    public void retireKnowledge(UUID version) {
        jdbc.sql("""
                update knowledge.knowledge set active_version_id = null, active_index_revision_id = null
                 where active_version_id = :version
                """).param("version", version).update();
        jdbc.sql("""
                update knowledge.index_revisions set superseded_at = now()
                 where version_id = :version and superseded_at is null
                """).param("version", version).update();
    }

    @Override
    public void supersedeInactive(UUID document) {
        jdbc.sql("""
                update knowledge.index_revisions i set superseded_at = now()
                from intake.documents d
                where d.id = :document and i.document_id = d.id and i.superseded_at is null
                  and i.id is distinct from d.active_index_revision_id
                  and (d.published_version_id is null or d.disposed_at is not null
                       or i.document_version_id is distinct from d.published_version_id
                       or i.pipeline_version_id = (select a.pipeline_version_id from ops.active_pipeline a
                                                    join iam.secured_resources r on r.organization_id = a.organization_id
                                                   where r.id = d.id))
                """).param("document", document).update();
    }
}
