// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao): 권한 조건은 판정 결과(ReadScope)가 붙임
package com.ekl.common.document.dao;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentRow;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.ReadScope;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DocumentDaoImpl extends BaseDao<DocumentRow> implements DocumentDao {
    DocumentDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("intake.documents", DocumentRow.class).secured().liveWhenNull("disposed_at"));
    }

    @Override
    public Optional<DocumentSummary> findSummary(ReadScope scope) {
        var condition = scope.condition("d.id");
        var parameters = new HashMap<String, Object>(condition.parameters());
        parameters.put("resourceId", scope.resourceId());
        return queryOne("""
                select d.id, d.title, d.owner_department_id, d.folder_id,
                       v.id as version_id, v.version_no, v.parse_status, d.row_version
                  from intake.documents d
                  left join intake.document_versions v on v.id = d.current_version_id
                 where d.id = :resourceId and d.disposed_at is null and """ + condition.sql(), parameters,
                (row, index) -> new DocumentSummary(
                        row.getObject("id", UUID.class),
                        row.getString("title"),
                        row.getObject("owner_department_id", UUID.class),
                        row.getObject("folder_id", UUID.class),
                        row.getObject("version_id", UUID.class),
                        row.getObject("version_no", Integer.class),
                        row.getString("parse_status"),
                        row.getLong("row_version")));
    }

    @Override
    public List<DocumentVersionSummary> findVersions(ReadScope scope) {
        var condition = scope.condition("d.id");
        var parameters = new HashMap<String, Object>(condition.parameters());
        parameters.put("resourceId", scope.resourceId());
        return queryList("""
                select v.id, v.version_no, v.parse_status, v.publish_state, v.created_at
                  from intake.document_versions v
                  join intake.documents d on d.id = v.document_id and d.disposed_at is null
                 where d.id = :resourceId and """ + condition.sql() + """

                 order by v.version_no desc
                """, parameters, (row, index) -> new DocumentVersionSummary(row.getObject("id", UUID.class),
                row.getInt("version_no"), row.getString("parse_status"), row.getString("publish_state"),
                row.getObject("created_at", OffsetDateTime.class)));
    }
}
