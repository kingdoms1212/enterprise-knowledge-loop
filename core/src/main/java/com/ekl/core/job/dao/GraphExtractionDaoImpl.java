// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 그래프 추출·개체·언급·관계 표의 소유 DAO, T를 top-level 레코드로
package com.ekl.core.job.dao;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import com.ekl.core.job.GraphRelation;

import com.ekl.core.ai.GraphExtractionPort.ExtractedGraph;
import com.ekl.core.job.GraphExtractionJob;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class GraphExtractionDaoImpl extends BaseDao<GraphRelation> implements GraphExtractionDao {
    private final JdbcClient jdbc;

    GraphExtractionDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.graph_relations", GraphRelation.class).open().version(null)
                .owns("knowledge.graph_extractions", "knowledge.graph_entities", "knowledge.graph_mentions"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<GraphExtractionJob> next(List<UUID> skipped, int maxText) {
        // Revisions still in use and keyword-indexed, oldest first. Candidate pipeline revisions are included, so an
        // evaluation before a pipeline switch sees the same graph search sees afterwards.
        var revision = jdbc.sql("""
                select i.id, sr.organization_id, sr.id,
                       case when i.document_id is null then 'KNOWLEDGE_VERSION' else 'DOCUMENT' end
                  from knowledge.index_revisions i
                  join iam.secured_resources sr on sr.id = coalesce(i.document_id, i.version_id)
                 where i.keyword_state = 'READY' and i.superseded_at is null
                   and not exists (select 1 from knowledge.graph_extractions g where g.index_revision_id = i.id)
                   and not (i.id = any(cast(:skipped as uuid[])))
                 order by i.created_at, i.id limit 1
                """).param("skipped", skipped.toArray(UUID[]::new))
                .query((row, i) -> new Object[] {row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getObject(3, UUID.class), row.getString(4)}).optional();
        if (revision.isEmpty()) return Optional.empty();
        var columns = revision.get();
        var text = new StringBuilder();
        for (var chunk : jdbc.sql("select text from knowledge.chunks where index_revision_id = :revision order by ordinal")
                .param("revision", columns[0]).query(String.class).list()) {
            if (text.length() + chunk.length() + 1 > maxText) break;
            if (!text.isEmpty()) text.append('\n');
            text.append(chunk);
        }
        return Optional.of(new GraphExtractionJob((UUID) columns[0], (UUID) columns[1], (UUID) columns[2],
                (String) columns[3], text.toString()));
    }

    @Override
    public boolean store(GraphExtractionJob job, ExtractedGraph graph) {
        var current = jdbc.sql("""
                select exists (select 1 from knowledge.index_revisions where id = :revision and superseded_at is null)
                """).param("revision", job.revision()).query(Boolean.class).single();
        if (!current) return false;
        var inserted = jdbc.sql("""
                insert into knowledge.graph_extractions (index_revision_id, organization_id, resource_id, resource_type,
                    ontology_version, mode, entity_count, relation_count)
                values (:revision, :org, :resource, :type, :ontology, :mode, :entities, :relations)
                on conflict (index_revision_id) do nothing
                """).param("revision", job.revision()).param("org", job.organization()).param("resource", job.resource())
                .param("type", job.type()).param("ontology", com.ekl.core.ai.GraphExtractionPort.ONTOLOGY_VERSION)
                .param("mode", graph.mode()).param("entities", graph.entities().size())
                .param("relations", graph.relations().size()).update();
        if (inserted == 0) return false;
        var ids = new ArrayList<UUID>();
        for (var entity : graph.entities()) {
            var name = entity.name().strip();
            var key = name.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            jdbc.sql("""
                    insert into knowledge.graph_entities (organization_id, entity_type, name, name_key)
                    values (:org, :type, :name, :key) on conflict (organization_id, entity_type, name_key) do nothing
                    """).param("org", job.organization()).param("type", entity.type()).param("name", name)
                    .param("key", key).update();
            var id = jdbc.sql("""
                    select id from knowledge.graph_entities
                     where organization_id = :org and entity_type = :type and name_key = :key
                    """).param("org", job.organization()).param("type", entity.type()).param("key", key)
                    .query(UUID.class).single();
            ids.add(id);
            jdbc.sql("""
                    insert into knowledge.graph_mentions (index_revision_id, entity_id) values (:revision, :entity)
                    on conflict do nothing
                    """).param("revision", job.revision()).param("entity", id).update();
        }
        for (var relation : graph.relations()) {
            var from = ids.get(relation.from());
            var to = ids.get(relation.to());
            if (from.equals(to)) continue;
            jdbc.sql("""
                    insert into knowledge.graph_relations (organization_id, index_revision_id, from_entity_id,
                        to_entity_id, relation_type)
                    values (:org, :revision, :from, :to, :type) on conflict do nothing
                    """).param("org", job.organization()).param("revision", job.revision()).param("from", from)
                    .param("to", to).param("type", relation.type()).update();
        }
        return true;
    }

    @Override
    public int closeReplaced() {
        return jdbc.sql("""
                update knowledge.graph_relations r set valid_to = now()
                  from knowledge.index_revisions i
                 where i.id = r.index_revision_id and r.valid_to is null and i.superseded_at is not null
                """).update();
    }
}
