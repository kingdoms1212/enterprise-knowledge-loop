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
import com.ekl.framework.dao.Values;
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
        var inserted = owned("knowledge.graph_extractions").insertOrIgnore(Values.of()
                .orNull("index_revision_id", job.revision())
                .orNull("organization_id", job.organization())
                .orNull("resource_id", job.resource())
                .orNull("resource_type", job.type())
                .orNull("ontology_version", com.ekl.core.ai.GraphExtractionPort.ONTOLOGY_VERSION)
                .orNull("mode", graph.mode())
                .orNull("entity_count", graph.entities().size())
                .orNull("relation_count", graph.relations().size()), "index_revision_id");
        if (inserted == 0) return false;
        var ids = new ArrayList<UUID>();
        for (var entity : graph.entities()) {
            var name = entity.name().strip();
            var key = name.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            owned("knowledge.graph_entities").insertOrIgnore(Values.of()
                    .orNull("organization_id", job.organization())
                    .orNull("entity_type", entity.type())
                    .orNull("name", name)
                    .orNull("name_key", key), "organization_id", "entity_type", "name_key");
            var id = jdbc.sql("""
                    select id from knowledge.graph_entities
                     where organization_id = :org and entity_type = :type and name_key = :key
                    """).param("org", job.organization()).param("type", entity.type()).param("key", key)
                    .query(UUID.class).single();
            ids.add(id);
            owned("knowledge.graph_mentions").insertOrIgnore(Values.of()
                    .orNull("index_revision_id", job.revision())
                    .orNull("entity_id", id));
        }
        for (var relation : graph.relations()) {
            var from = ids.get(relation.from());
            var to = ids.get(relation.to());
            if (from.equals(to)) continue;
            insertOrIgnore(Values.of()
                    .orNull("organization_id", job.organization())
                    .orNull("index_revision_id", job.revision())
                    .orNull("from_entity_id", from)
                    .orNull("to_entity_id", to)
                    .orNull("relation_type", relation.type()));
        }
        return true;
    }

    @Override
    public int closeReplaced() {
        // [고유 SQL] 다른 표와 엮어 고침(update-from)
        return jdbc.sql("""
                update knowledge.graph_relations r set valid_to = now()
                  from knowledge.index_revisions i
                 where i.id = r.index_revision_id and r.valid_to is null and i.superseded_at is not null
                """).update();
    }
}
