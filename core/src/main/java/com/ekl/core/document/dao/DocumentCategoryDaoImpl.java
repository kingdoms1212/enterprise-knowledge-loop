// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리): AI 제안과 사람 확정
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 분류 제안 표의 소유 DAO(문서 잠금·분류 확정은 DocumentDao, 감사는 AuditDao)
// [S096] 2026-12-31 제안 저장을 다시 한 문장으로(Base insertOrIgnoreIf): 현재 판 확인과 넣기 사이의 틈을 없앰
package com.ekl.core.document.dao;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.ai.DocumentCategoryPort;
import com.ekl.core.document.DocumentCategory;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import com.ekl.core.document.DocumentCategorySuggestion;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
/** The owner of category suggestions; the confirmed category is written by the document owner DAO. */
class DocumentCategoryDaoImpl extends BaseDao<DocumentCategorySuggestion> implements DocumentCategoryDao {
    private final JdbcClient jdbc;

    DocumentCategoryDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("intake.document_category_suggestions", DocumentCategorySuggestion.class).open()
                .organization(null).id(null).version(null));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<DocumentCategory.Job> next(List<UUID> skipped, int maxText) {
        return jdbc.sql("""
                select v.id, d.id, d.title,
                       left(coalesce((select string_agg(s.segment->>'text', E'\\n' order by s.ordinal)
                                        from jsonb_array_elements(v.parse_result) with ordinality as s(segment, ordinal)),
                                     ''), :max)
                  from intake.documents d
                  join intake.document_versions v on v.id = d.current_version_id and v.document_id = d.id
                 where d.disposed_at is null and v.parse_status = 'PARSED'
                   and not exists (select 1 from intake.document_category_suggestions s where s.document_version_id = v.id)
                   and not (v.id = any(cast(:skipped as uuid[])))
                 order by v.created_at, v.id limit 1
                """).param("max", maxText).param("skipped", skipped.toArray(UUID[]::new))
                .query((row, i) -> new DocumentCategory.Job(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getString(3), row.getString(4))).optional();
    }

    @Override
    public boolean store(DocumentCategory.Job job, DocumentCategoryPort.CategorySuggestion suggestion) {
        // Only while it is still the document's current version: the check and the insert are one statement, so a
        // newer upload or disposal in between leaves no suggestion for the old version.
        return insertOrIgnoreIf(Values.of("document_version_id", job.version())
                .orNull("document_id", job.document())
                .orNull("category", suggestion.category())
                .orNull("reason", suggestion.reason())
                .orNull("flags", suggestion.flags().toArray(String[]::new))
                .orNull("mode", suggestion.mode())
                .orNull("model", suggestion.model())
                .orNull("prompt_version_id", suggestion.promptVersionId()), """
                exists (select 1 from intake.documents
                         where id = :c_document and current_version_id = :c_version and disposed_at is null)""",
                java.util.Map.of("c_document", job.document(), "c_version", job.version()),
                "document_version_id") == 1;
    }

    @Override
    public Optional<String> confirmed(UUID document) {
        return jdbc.sql("select category from intake.documents where id = :id").param("id", document)
                .query((row, i) -> Optional.ofNullable(row.getString(1))).optional().flatMap(value -> value);
    }

    @Override
    public Optional<DocumentCategory.Suggestion> currentSuggestion(UUID document) {
        return jdbc.sql("""
                select s.category, s.reason, s.flags, s.mode, s.created_at
                  from intake.documents d
                  join intake.document_category_suggestions s on s.document_version_id = d.current_version_id
                 where d.id = :id
                """).param("id", document)
                .query((row, i) -> new DocumentCategory.Suggestion(row.getString(1), row.getString(2),
                        Arrays.asList((String[]) row.getArray(3).getArray()), row.getString(4),
                        row.getObject(5, OffsetDateTime.class))).optional();
    }

    @Override
    public Optional<DocumentCategory.View> view(UUID document) {
        var suggestion = currentSuggestion(document).orElse(null);
        return jdbc.sql("""
                select category, category_decided_at, category_override_reason from intake.documents where id = :id
                """).param("id", document)
                .query((row, i) -> new DocumentCategory.View(row.getString(1), row.getObject(2, OffsetDateTime.class),
                        row.getString(3), suggestion, false)).optional();
    }

}
