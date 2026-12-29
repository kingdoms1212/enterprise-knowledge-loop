// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S014] 2026-11-29 파이프라인 전환 중 이전 색인으로 검색 유지
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S061] 2026-12-10 GraphRAG: 권한 필터를 통과한 출처의 엔티티·관계만 따라가는 그래프 확장
// [S083] 2026-12-30 행동을 묻는 질문에 절차 문서 자리 보장(카테고리는 필터가 아니라 우선순위)
package com.ekl.core.retrieval.dao;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.ekl.common.acl.SearchFilter;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.retrieval.DevelopmentEmbedding;
import com.ekl.core.retrieval.EmbeddingModel;
import com.ekl.core.retrieval.DocumentQuery;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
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
     * The same search filter applies to both.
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
    /**
     * Search filter as plain comparisons (ADR15, design 6.5.2). Core computed the ACL id sets, clearance and scope
     * values (SearchFilter); this condition only compares policy columns with them. It decides like
     * AuthorizationBlo.evaluatePolicy for READ and SEARCH together: allowed ACL, not blocked, classification within
     * clearance, scope values under RESTRICTED modes, no DENY, blocked, archived or missing policy on the ancestor
     * path, and every source (closure) readable under the same conditions for its required action. Missing lookup
     * rows for the current parent or a direct dependency make the resource not allowed.
     */
    private static final String PERMITTED = " " + """
            p.organization_id = :org
            and p.acl_id in (select unnest(cast(:search_acls as uuid[])))
            and not p.blocked
            and coalesce(p.classification_level <= :clearance, false)
            and %s
            and %s
            and %s
            and not exists (
                select 1 from iam.resource_dependencies dep
                 where dep.resource_id = p.resource_id and dep.released_by_review_id is null
                   and not exists (select 1 from iam.resource_dependency_closure dc
                                    where dc.resource_id = dep.resource_id
                                      and dc.source_resource_id = dep.depends_on_resource_id
                                      and dc.action = dep.required_action))
            and not exists (
                select 1 from iam.resource_dependency_closure c
                  left join iam.resource_policies sp on sp.resource_id = c.source_resource_id
                       and sp.organization_id = p.organization_id
                 where c.resource_id = p.resource_id
                   and (sp.resource_id is null or sp.resource_id = p.resource_id or sp.blocked
                        or not coalesce(sp.classification_level <= :clearance, false)
                        or (c.action || ':' || cast(sp.acl_id as text)) not in (select unnest(cast(:source_grants as text[])))
                        or not (%s) or not (%s) or not (%s)))
            """.formatted(live("p"), scoped("p"), path("p", "pp", "ap", "ap.acl_id in (select unnest(cast(:denied_acls as uuid[])))"),
            live("sp"), scoped("sp"),
            path("sp", "spp", "sap", "(c.action || ':' || cast(sap.acl_id as text)) in (select unnest(cast(:source_denials as text[])))"));
    /**
     * The index one pipeline version built for the published resources, whether or not that pipeline is active:
     * evaluation runs on it before a switch (release gate). Revisions are matched to the published version and the
     * current policy revision, so a stale candidate revision is never searched.
     */
    private static final String PIPELINE_INDEXED = """
            select d.id as resource_id, 'DOCUMENT' as resource_type, v.id as version_id, v.version_no, d.title,
                   p.acl_id, p.policy_revision, i.id as revision_id, i.vector_state = 'READY' as vector_ready
              from intake.documents d
              join intake.document_versions v on v.id = d.published_version_id and v.publish_state = 'PUBLISHED'
              join iam.resource_policies p on p.resource_id = d.id and not p.blocked
              join knowledge.index_revisions i on i.document_id = d.id and i.document_version_id = v.id
                 and i.pipeline_version_id = :pipeline
             where p.organization_id = :org and d.disposed_at is null and i.keyword_state = 'READY'
                and i.superseded_at is null and i.policy_revision = p.policy_revision
            union all
            select v.id, 'KNOWLEDGE_VERSION', v.id, v.version_no, k.title, p.acl_id, p.policy_revision,
                   i.id, i.vector_state = 'READY'
              from knowledge.knowledge k
              join knowledge.knowledge_versions v on v.id = k.active_version_id and v.state = 'PUBLISHED'
              join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id and not p.blocked
              join knowledge.index_revisions i on i.version_id = v.id and i.pipeline_version_id = :pipeline
             where k.organization_id = :org and i.keyword_state = 'READY'
                and i.superseded_at is null and i.policy_revision = p.policy_revision
                and (v.effective_from is null or v.effective_from <= statement_timestamp())
                and (v.expires_at is null or v.expires_at > statement_timestamp())
            """;
    private static final String ELIGIBLE = eligible(INDEXED);
    private static final String PIPELINE_ELIGIBLE = eligible(PIPELINE_INDEXED);
    private final JdbcClient jdbc;
    private final JsonMapper json;
    /** [S083] Also treat two names as the same entity when every word of the shorter is a word of the longer. */
    private final boolean wordMatch;

    private static String eligible(String indexed) {
        return """
                select i.* from (
                """ + indexed + """
                ) i join iam.resource_policies p on p.resource_id = i.resource_id and p.acl_id = i.acl_id
                    and p.policy_revision = i.policy_revision
                  join iam.secured_resources sr on sr.id = p.resource_id and sr.organization_id = p.organization_id
                    and sr.resource_type = i.resource_type
                 where """ + PERMITTED;
    }

    /** The policy row exists for the organization like AuthorizationDao.loadPolicy reads it. */
    private static String live(String policy) {
        return """
                exists (select 1 from iam.secured_resources s_%1$s where s_%1$s.id = %1$s.resource_id
                         and s_%1$s.organization_id = %1$s.organization_id)
                and exists (select 1 from iam.acls a_%1$s where a_%1$s.id = %1$s.acl_id
                         and a_%1$s.organization_id = %1$s.organization_id)
                and not exists (select 1 from intake.documents d_%1$s where d_%1$s.id = %1$s.resource_id
                         and d_%1$s.disposed_at is not null)
                and not exists (select 1 from intake.document_folders f_%1$s where f_%1$s.id = %1$s.resource_id
                         and f_%1$s.archived_at is not null)""".formatted(policy);
    }

    /** RESTRICTED dimensions need one of the subject's values; NOT_APPLICABLE needs none. */
    private static String scoped(String policy) {
        return java.util.stream.Stream.of("DEPARTMENT", "CUSTOMER", "PROJECT").map(dimension -> """
                (%1$s.%2$s_scope_mode = 'NOT_APPLICABLE' or (%1$s.%2$s_scope_mode = 'RESTRICTED' and exists (
                    select 1 from iam.resource_scope_values v_%1$s
                     where v_%1$s.resource_id = %1$s.resource_id and v_%1$s.dimension = '%3$s'
                       and coalesce(v_%1$s.department_id, v_%1$s.customer_id, v_%1$s.project_id)
                           = any(cast(:%2$s_scopes as uuid[])))))""".formatted(policy, dimension.toLowerCase(), dimension))
                .collect(Collectors.joining("\n and "));
    }

    /** Every policy ancestor exists, is not blocked or archived, and carries no DENY for the subject. */
    private static String path(String policy, String paths, String ancestor, String denied) {
        return """
                (%1$s.parent_resource_id is null or exists (select 1 from iam.resource_policy_paths %2$s_p
                     where %2$s_p.resource_id = %1$s.resource_id and %2$s_p.ancestor_resource_id = %1$s.parent_resource_id))
                and not exists (select 1 from iam.resource_policy_paths %2$s
                     left join iam.resource_policies %3$s on %3$s.resource_id = %2$s.ancestor_resource_id
                          and %3$s.organization_id = %1$s.organization_id
                    where %2$s.resource_id = %1$s.resource_id
                      and (%3$s.resource_id is null or %3$s.blocked or %4$s or not (%5$s)))"""
                .formatted(policy, paths, ancestor, denied, live(ancestor));
    }

    DocumentQueryDaoImpl(JdbcClient jdbc, JsonMapper json,
                         @org.springframework.beans.factory.annotation.Value("${ekl.retrieval.graph-word-match:false}")
                         boolean wordMatch) {
        this.wordMatch = wordMatch;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<Pipeline> pipeline(UUID organization) {
        return pipeline(organization, null);
    }

    @Override
    public Optional<Pipeline> pipeline(UUID organization, UUID version) {
        var source = version == null
                ? "ops.active_pipeline p join ops.pipeline_versions version on version.id = p.pipeline_version_id"
                : "(select cast(:org as uuid) as organization_id, cast(:version as uuid) as pipeline_version_id) p"
                  + " join ops.pipeline_versions version on version.id = p.pipeline_version_id";
        return jdbc.sql("""
                select p.pipeline_version_id, coalesce(e.revision, 0), m.id, m.embedding_dim, m.name, m.runtime, r.name,
                       version.chunk_config ->> 'keyword', version.prompt_id
                """ + " from " + source + "\n" + """
                  left join iam.policy_epoch e on e.organization_id = p.organization_id
                  left join ops.model_versions r on r.id = version.reranker_model_id and r.role = 'RERANKER'
                     and r.runtime = :rerankRuntime
                  left join ops.model_versions m on m.id = version.embedding_model_id
                     and m.runtime in (:runtime, :modelRuntime) and m.role = 'EMBEDDING' and m.embedding_dim between 16 and 1024
                     and exists (select 1 from pg_extension where extname = 'vector')
                     and exists (select 1 from information_schema.columns where table_schema = 'knowledge'
                                 and table_name = 'chunk_embeddings' and column_name = 'embedding')
                 where p.organization_id = :org
                """).param("org", organization).param("version", version).param("runtime", DevelopmentEmbedding.RUNTIME)
                .param("modelRuntime", EmbeddingModel.MODEL_RUNTIME).param("rerankRuntime", EmbeddingModel.RERANK_RUNTIME)
                .query((row, index) -> {
                    var model = row.getObject(3, UUID.class);
                    return new Pipeline(row.getObject(1, UUID.class), row.getLong(2), model == null ? null
                            : new EmbeddingModel(model, row.getString(5), row.getString(6), row.getInt(4)), row.getString(7),
                            row.getString(8), row.getString(9));
                }).optional();
    }

    @Override
    public List<UUID> indexed(UUID organization, String type) {
        return jdbc.sql("select resource_id from (" + INDEXED + ") indexed where resource_type = :type")
                .param("org", organization).param("type", type).query(UUID.class).list();
    }

    @Override
    public List<UUID> eligible(SearchFilter filter) {
        if (filter.isEmpty()) return List.of();
        return bind(jdbc.sql("select resource_id from (" + ELIGIBLE + ") eligible"), filter).query(UUID.class).list();
    }

    @Override
    public List<UUID> permitted(SearchFilter filter, String type) {
        if (filter.isEmpty()) return List.of();
        return bind(jdbc.sql("""
                select p.resource_id from iam.resource_policies p
                  join iam.secured_resources sr on sr.id = p.resource_id and sr.organization_id = p.organization_id
                 where sr.resource_type = :type and """ + PERMITTED), filter).param("type", type).query(UUID.class).list();
    }

    private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec statement, SearchFilter filter) {
        return statement.param("org", filter.organizationId())
                .param("search_acls", uuids(filter.searchAclIds()))
                .param("denied_acls", uuids(filter.deniedAclIds()))
                .param("clearance", filter.clearance())
                .param("department_scopes", uuids(filter.scopeValues("DEPARTMENT")))
                .param("customer_scopes", uuids(filter.scopeValues("CUSTOMER")))
                .param("project_scopes", uuids(filter.scopeValues("PROJECT")))
                .param("source_grants", pairs(filter.sourceAclIds()))
                .param("source_denials", pairs(filter.sourceDeniedAclIds()));
    }

    /** PostgreSQL array literal; the values are UUIDs and permission codes, so no quoting is needed. */
    private static String uuids(Collection<UUID> values) {
        return values.stream().map(UUID::toString).sorted().collect(Collectors.joining(",", "{", "}"));
    }

    private static String pairs(Map<String, java.util.Set<UUID>> values) {
        return values.entrySet().stream().flatMap(entry -> entry.getValue().stream().map(acl -> entry.getKey() + ":" + acl))
                .sorted().collect(Collectors.joining(",", "{", "}"));
    }

    @Override
    public List<Hit> search(SearchFilter filter, String keywords, Pipeline pipeline, String vector, int limit) {
        return search(false, filter, keywords, pipeline, vector, limit);
    }

    @Override
    public List<Hit> searchPipelineIndex(SearchFilter filter, String keywords, Pipeline pipeline, String vector, int limit) {
        return search(true, filter, keywords, pipeline, vector, limit);
    }

    private List<Hit> search(boolean pipelineIndex, SearchFilter filter, String keywords, Pipeline pipeline, String vector,
                             int limit) {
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
                with eligible as (
                """ + (pipelineIndex ? PIPELINE_ELIGIBLE : ELIGIBLE) + """
                ), keyword_rank as (
                    select c.id, row_number() over (order by ts_rank(c.search_tsv, term.q) desc, c.id) as position
                      from eligible i join knowledge.chunks c on c.index_revision_id = i.revision_id and c.acl_id = i.acl_id
                      cross join to_tsquery('simple', cast(:keywords as text)) as term(q)
                     where c.search_tsv @@ term.q order by position limit 20
                ), vector_rank as (
                """ + vectorRank + """
                ), fused as (
                    select coalesce(k.id, v.id) as id, cast(k.position as integer) as keyword_position,
                           cast(v.position as integer) as vector_position,
                           coalesce(1.0 / (60 + k.position), 0) + coalesce(1.0 / (60 + v.position), 0) as score
                      from keyword_rank k full join vector_rank v on v.id = k.id
                )
                select c.id, i.revision_id, i.resource_id, i.resource_type, i.version_id, i.acl_id,
                       i.policy_revision, i.version_no, i.title, (c.source_locator ->> 'page')::integer,
                       (c.source_locator ->> 'paragraph')::integer, c.text, f.score, i.vector_ready,
                       f.keyword_position, f.vector_position
                  from fused f join knowledge.chunks c on c.id = f.id
                  join eligible i on i.revision_id = c.index_revision_id and i.acl_id = c.acl_id
                 order by f.score desc, c.id limit :limit
                """;
        var statement = bind(jdbc.sql(sql), filter).param("keywords", keywords).param("limit", limit);
        if (pipelineIndex) statement = statement.param("pipeline", pipeline.id());
        if (vector != null) statement = statement.param("vector", vector).param("dimensions", pipeline.model().dimensions())
                .param("model", pipeline.model().id());
        return statement.query((row, index) -> new Hit(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                row.getObject(3, UUID.class), row.getString(4), row.getObject(5, UUID.class), row.getObject(6, UUID.class),
                row.getLong(7), row.getInt(8), row.getString(9), row.getObject(10, Integer.class),
                row.getObject(11, Integer.class), row.getString(12), row.getFloat(13), row.getBoolean(14),
                row.getObject(15, Integer.class), row.getObject(16, Integer.class), null, null, null)).list();
    }

    @Override
    public List<UUID> eligibleRevisions(SearchFilter filter, UUID resource) {
        var sql = "select e.revision_id from (" + ELIGIBLE + ") e where e.resource_id = :resource";
        return bind(jdbc.sql(sql), filter).param("resource", resource).query(UUID.class).list();
    }

    @Override
    public List<Neighbor> neighbors(List<UUID> chunks, int chars) {
        return jdbc.sql("""
                with hit as (
                    select h.id, h.index_revision_id, h.acl_id, h.ordinal from knowledge.chunks h
                     where h.id = any(cast(:chunks as uuid[]))
                ), near as (
                    select hit.id as hit_id, n.id, n.ordinal, abs(n.ordinal - hit.ordinal) as distance, n.text,
                           sum(length(n.text)) over (partition by hit.id order by abs(n.ordinal - hit.ordinal), n.ordinal)
                               - length(n.text) as before
                      from hit join knowledge.chunks n on n.index_revision_id = hit.index_revision_id
                       and n.acl_id = hit.acl_id
                )
                select hit_id, id, ordinal, distance, text from near where before <= :chars
                 order by hit_id, distance, ordinal
                """).param("chunks", chunks.toArray(UUID[]::new)).param("chars", chars)
                .query((row, i) -> new Neighbor(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getInt(3), row.getInt(4), row.getString(5))).list();
    }

    @Override
    public java.util.Map<UUID, String> documentCategories(List<UUID> versions) {
        var result = new java.util.HashMap<UUID, String>();
        jdbc.sql("""
                select v.id, coalesce(d.category, s.category)
                  from intake.document_versions v
                  join intake.documents d on d.id = v.document_id
                  left join intake.document_category_suggestions s on s.document_version_id = v.id
                 where v.id = any(cast(:versions as uuid[]))
                """).param("versions", versions.toArray(UUID[]::new))
                .query((row, i) -> { if (row.getString(2) != null) result.put(row.getObject(1, UUID.class), row.getString(2)); return null; })
                .list();
        return result;
    }

    @Override
    public List<Hit> graphNeighbors(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, List<UUID> seeds,
                                    String keywords, int depth, int limit) {
        if (seeds.isEmpty() || limit < 1) return List.of();
        var sql = """
                with recursive eligible as (
                """ + (pipelineIndex ? PIPELINE_ELIGIBLE : ELIGIBLE) + """
                ), mentioned as (
                    select distinct m.entity_id, m.index_revision_id as seed_revision from knowledge.graph_mentions m
                      join eligible e on e.revision_id = m.index_revision_id
                     where m.index_revision_id = any(cast(:seeds as uuid[]))
                ), seed_entities as (
                    -- Entity resolution: the same thing named a little more or less specifically in another resource
                    -- ("모델 응답 지연" / "임베딩 모델 응답 지연") counts as the same entity when one name key contains
                    -- the other (4 characters or more). A cause in one record is the problem a runbook starts from, so
                    -- SYMPTOM and CAUSE match each other. Only names, never text, are compared.
                    -- via: the entity as the seed resource names it, for the link the reranker reads.
                    select entity_id, seed_revision, entity_id as via from mentioned
                    union
                    select other.id, s.seed_revision, s.entity_id from mentioned s
                      join knowledge.graph_entities seed on seed.id = s.entity_id
                      join knowledge.graph_entities other on other.organization_id = seed.organization_id
                       and (other.entity_type = seed.entity_type
                            or (other.entity_type in ('SYMPTOM', 'CAUSE') and seed.entity_type in ('SYMPTOM', 'CAUSE')))
                       and other.id <> seed.id
                       and least(length(seed.name_key), length(other.name_key)) >= 4
                       and (strpos(other.name_key, seed.name_key) > 0 or strpos(seed.name_key, other.name_key) > 0
                            -- [S083] Word match: "적립 이벤트 중단" / "적립 이벤트 소비자 중단". The shorter name has two
                            -- words or more, and every one of them is a word of the other name.
                            or (cast(:wordMatch as boolean)
                                and least(cardinality(string_to_array(lower(seed.name), ' ')),
                                          cardinality(string_to_array(lower(other.name), ' '))) >= 2
                                and (string_to_array(lower(seed.name), ' ') <@ string_to_array(lower(other.name), ' ')
                                     or string_to_array(lower(other.name), ' ') <@ string_to_array(lower(seed.name), ' '))))
                       -- Only names this index uses: entities extracted from another pipeline's index (a candidate)
                       -- or a superseded revision must not change how this index is walked.
                       and exists (select 1 from knowledge.graph_mentions om
                                     join eligible oe on oe.revision_id = om.index_revision_id where om.entity_id = other.id)
                ), edges as (
                    select r.id, r.from_entity_id as a, r.to_entity_id as b from knowledge.graph_relations r
                      join eligible e on e.revision_id = r.index_revision_id
                     where r.organization_id = :org and r.valid_to is null
                ), walk(entity_id, depth, seed_revision, via, path) as (
                    -- [S077] path: the relations followed, in order, so the answer can show how a source was reached.
                    select entity_id, 0, seed_revision, via, cast(array[] as uuid[]) from seed_entities
                    union all
                    select case when w.entity_id = ed.a then ed.b else ed.a end, w.depth + 1, w.seed_revision, w.via,
                           w.path || ed.id
                      from walk w join edges ed on w.entity_id = ed.a or w.entity_id = ed.b
                     where w.depth < :depth
                ) cycle entity_id set looped using visited, reached as (
                    select distinct on (entity_id) entity_id, depth, seed_revision, via, path from walk
                     order by entity_id, depth, seed_revision, via, path
                ), candidates as (
                    select distinct on (m.index_revision_id) m.index_revision_id as revision_id, r.depth,
                           count(*) over (partition by m.index_revision_id) as shared, r.seed_revision, r.via,
                           r.entity_id as reached, r.path
                      from knowledge.graph_mentions m join reached r on r.entity_id = m.entity_id
                      join eligible e on e.revision_id = m.index_revision_id
                     where not (m.index_revision_id = any(cast(:seeds as uuid[])))
                     order by m.index_revision_id, r.depth, r.seed_revision, r.via, r.entity_id
                ), targets as (
                    select * from candidates order by depth, shared desc, revision_id limit :limit
                )
                select c.id, i.revision_id, i.resource_id, i.resource_type, i.version_id, i.acl_id,
                       i.policy_revision, i.version_no, i.title, (c.source_locator ->> 'page')::integer,
                       (c.source_locator ->> 'paragraph')::integer, c.text, i.vector_ready, t.depth + 1,
                       s.title || ' → ' || v.name,
                       t.seed_revision, s.title, t.via, v.name, t.path,
                       array(select gr.relation_type from unnest(t.path) with ordinality u(id, ord)
                               join knowledge.graph_relations gr on gr.id = u.id order by u.ord),
                       t.reached, rv.name
                  from targets t join eligible i on i.revision_id = t.revision_id
                  join eligible s on s.revision_id = t.seed_revision
                  join knowledge.graph_entities v on v.id = t.via
                  join knowledge.graph_entities rv on rv.id = t.reached
                  cross join lateral (
                    select ch.* from knowledge.chunks ch
                     where ch.index_revision_id = i.revision_id and ch.acl_id = i.acl_id
                     -- A heading alone says nothing a reader can act on: prefer a body paragraph.
                     order by length(ch.text) < 30, ts_rank(ch.search_tsv, to_tsquery('simple', cast(:keywords as text))) desc,
                              ch.ordinal
                     limit 1) c
                 order by t.depth, t.shared desc, c.id
                """;
        var statement = bind(jdbc.sql(sql), filter).param("seeds", seeds.toArray(UUID[]::new))
                .param("depth", depth).param("limit", limit).param("keywords", keywords).param("wordMatch", wordMatch);
        if (pipelineIndex) statement = statement.param("pipeline", pipeline.id());
        return statement.query((row, index) -> new Hit(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                row.getObject(3, UUID.class), row.getString(4), row.getObject(5, UUID.class), row.getObject(6, UUID.class),
                row.getLong(7), row.getInt(8), row.getString(9), row.getObject(10, Integer.class),
                row.getObject(11, Integer.class), row.getString(12), 0f, row.getBoolean(13), null, null,
                row.getInt(14), row.getString(15), new DocumentQuery.GraphPath(row.getObject(16, UUID.class),
                        row.getString(17), row.getObject(18, UUID.class), row.getString(19),
                        List.of((UUID[]) row.getArray(20).getArray()), List.of((String[]) row.getArray(21).getArray()),
                        row.getObject(22, UUID.class), row.getString(23)))).list();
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
                       Map<String, Hit> context, Trace trace) {
        jdbc.sql("""
                insert into ops.rag_requests (id, organization_id, actor_id, issue_id, policy_epoch,
                    pipeline_version_id, status, question_hash, latency_ms, retrieval_config_hash, outcome_reason,
                    retrieval_config, filter_acl_count, stage_ms, generation_mode, flags, token_usage)
                values (:id, :org, :actor, :issueId, :epoch, :pipeline, :status, :hash, :latency, :config, :reason,
                    :configName, :filterAcls, cast(:stageMs as jsonb), :mode, cast(:flags as text[]), cast(:usage as jsonb))
                """).param("id", response.requestId()).param("org", session.organizationId())
                .param("actor", session.accountId()).param("issueId", issueId).param("epoch", pipeline.epoch())
                .param("pipeline", pipeline.id()).param("status", response.status()).param("hash", questionHash)
                .param("latency", latency).param("config", CONFIGS.get(retrievalConfig)).param("reason", auditReason)
                .param("configName", retrievalConfig).param("filterAcls", trace.filterAcls())
                .param("stageMs", json.writeValueAsString(trace.stageMs())).param("mode", trace.generationMode())
                .param("flags", "{" + String.join(",", trace.flags()) + "}")
                .param("usage", trace.usage() == null ? null : json.writeValueAsString(usage(trace)))
                .update();
        int rank = 0;
        for (var hit : retrieved) {
            source(response.requestId(), "RETRIEVED", ++rank, hit, null, hit.rank(), hit.keywordRank(), hit.vectorRank(),
                    hit.graphHops());
            if (hit.path() != null) path(response.requestId(), rank, hit);
        }
        rank = 0;
        for (var hit : trace.reranked()) {
            var score = trace.rerankScores().get(hit.chunk());
            source(response.requestId(), "RERANKED", ++rank, hit, null, score == null ? null : score.floatValue(), null, null,
                    null);
        }
        rank = 0;
        var acls = new HashSet<UUID>();
        for (var entry : context.entrySet()) {
            source(response.requestId(), "CONTEXT", ++rank, entry.getValue(), entry.getKey(), entry.getValue().rank(),
                    null, null, null);
            acls.add(entry.getValue().acl());
        }
        rank = 0;
        for (var citation : response.sources()) {
            var hit = context.get(citation.citationKey());
            source(response.requestId(), "CITED", ++rank, hit, citation.citationKey(), hit.rank(), null, null, null);
        }
        for (var acl : acls) {
            jdbc.sql("insert into ops.rag_request_acls (rag_request_id, acl_id) values (:id, :acl)")
                    .param("id", response.requestId()).param("acl", acl).update();
        }
    }

    /** [S077] The evidence path of a graph hit, by id only (names are put back when someone reads the trace). */
    private void path(UUID request, int rank, Hit hit) {
        var path = hit.path();
        jdbc.sql("""
                insert into ops.rag_request_paths (request_id, rank, chunk_id, seed_revision_id, via_entity_id, relation_ids,
                    reached_entity_id)
                values (:id, :rank, :chunk, :seed, :via, cast(:relations as uuid[]), :reached)
                """).param("id", request).param("rank", rank).param("chunk", hit.chunk())
                .param("seed", path.seedRevision()).param("via", path.via())
                .param("relations", path.relations().toArray(UUID[]::new)).param("reached", path.reached()).update();
    }

    private void source(UUID request, String stage, int rank, Hit hit, String key, Float score, Integer keywordRank,
                        Integer vectorRank, Integer graphHops) {
        jdbc.sql("""
                insert into ops.rag_request_sources (request_id, stage, chunk_id, index_revision_id, rank, score, citation_key,
                    keyword_rank, vector_rank, graph_hops)
                values (:id, :stage, :chunk, :revision, :rank, :score, :key, :keywordRank, :vectorRank, :graphHops)
                """).param("id", request).param("stage", stage).param("chunk", hit.chunk())
                .param("revision", hit.revision()).param("rank", rank).param("score", score).param("key", key)
                .param("keywordRank", keywordRank).param("vectorRank", vectorRank).param("graphHops", graphHops)
                .update();
    }

    // [S058] 2026-12-09 토큰 사용량과 함께 답변에 적용된 보안 전제 버전을 남긴다
    private static Map<String, Object> usage(com.ekl.core.retrieval.DocumentQuery.Trace trace) {
        var usage = new java.util.LinkedHashMap<String, Object>();
        usage.put("input_tokens", trace.usage().inputTokens());
        usage.put("output_tokens", trace.usage().outputTokens());
        if (trace.securityPolicy() != null) usage.put("security_policy", trace.securityPolicy());
        return usage;
    }
}
