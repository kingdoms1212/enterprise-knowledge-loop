// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S090] 2026-12-30 목록을 권한 조건 붙인 SQL 한 번으로(후보마다 판정·조회하던 N+1 없앰)
// [S091] 2026-12-30 표 소유: 문서함 화면 조회만 하는 QueryDao(쓰기 없음)
package com.ekl.core.document.dao;

import com.ekl.core.document.FolderEntry;
import com.ekl.core.document.DocumentEntry;
import com.ekl.core.document.DocumentLibraryCursor;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentRow;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.folder.FolderSummary;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.framework.dao.QueryDao;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.session.SessionContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DocumentLibraryDaoImpl extends QueryDao implements DocumentLibraryDao {
    DocumentLibraryDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<UUID> department(SessionContext session) {
        return sql("""
                select department_id from iam.assignments
                 where id = :assignment and organization_id = :org and employment_id = :employment
                """).param("assignment", session.assignmentId()).param("org", session.organizationId())
                .param("employment", session.employmentId()).query(UUID.class).optional();
    }

    @Override
    public boolean ownsDocument(SessionContext session, UUID document) {
        return sql("""
                select exists (select 1 from iam.secured_resources
                  where id = :id and organization_id = :org and owner_id = :actor and resource_type = 'DOCUMENT')
                """).param("id", document).param("org", session.organizationId())
                .param("actor", session.accountId()).query(Boolean.class).single();
    }

    @Override
    public java.util.Optional<java.time.OffsetDateTime> emergencyUntil(SessionContext session, UUID document) {
        return sql("""
                select max(expires_at) from iam.emergency_access_grants
                 where organization_id = :org and resource_id = :id and requester_id = :actor and state = 'APPROVED'
                   and valid_from <= statement_timestamp() and expires_at > statement_timestamp()
                """).param("org", session.organizationId()).param("id", document)
                .param("actor", session.accountId()).query(java.time.OffsetDateTime.class).optional();
    }

    @Override
    public List<DocumentEntry> documents(SessionContext s, UUID department, DocumentLibrary.View view,
                                         UUID folder, DocumentLibraryCursor after, int limit, ReadAccess read) {
        var readable = readableBy("d.id", read);
        var parameters = new HashMap<String, Object>(readable.parameters());
        parameters.put("org", s.organizationId());
        parameters.put("actor", s.accountId());
        parameters.put("assignment", s.assignmentId());
        parameters.put("dept", department);
        parameters.put("folder", folder);
        parameters.put("view", view.name());
        parameters.put("afterTime", after == null ? null : after.orderTime());
        parameters.put("afterId", after == null ? null : after.id());
        parameters.put("limit", limit);
        return queryList("""
                with candidates as (
                    select d.id, d.title, d.owner_department_id, d.folder_id, d.row_version,
                           v.id as version_id, v.version_no, v.parse_status,
                           p.classification_level, p.acl_origin,
                           coalesce(v.created_at, d.created_at) as updated_at,
                           case when :view = 'RECENT' then greatest(seen.occurred_at, v.created_at, d.created_at)
                                else coalesce(v.created_at, d.created_at) end as sort_at
                      from intake.documents d
                      join iam.secured_resources r on r.id = d.id and r.organization_id = :org
                      join iam.resource_policies p on p.resource_id = d.id and p.organization_id = :org
                      left join intake.document_versions v on v.id = d.current_version_id
                      left join lateral (
                          select a.occurred_at from audit.audit_events a
                           where :view = 'RECENT' and a.organization_id = :org and a.actor_id = :actor
                             and a.actor_assignment_id = :assignment and a.target_resource_id = d.id
                             and a.action = 'READ' and a.decision = 'ALLOW'
                           order by a.occurred_at desc limit 1
                      ) seen on true
                     where d.disposed_at is null
                       and (cast(:folder as uuid) is null or d.folder_id = :folder)
                       and case :view
                           when 'MY_DEPARTMENT' then d.owner_department_id = :dept
                                and d.folder_id is not distinct from cast(:folder as uuid)
                           when 'UPLOADED_BY_ME' then exists (select 1 from intake.document_versions owned
                               where owned.document_id = d.id and owned.created_by = :actor)
                           when 'SHARED' then d.owner_department_id <> :dept
                           when 'RECENT' then seen.occurred_at is not null or r.owner_id = :actor
                           else false end
                       and""" + readable.sql() + """
                )
                select * from candidates
                 where cast(:afterTime as timestamptz) is null or (sort_at, id) < (:afterTime, :afterId)
                 order by sort_at desc, id desc limit :limit
                """, parameters, (row, index) -> new DocumentEntry(
                new DocumentSummary(row.getObject("id", UUID.class), row.getString("title"),
                        row.getObject("owner_department_id", UUID.class), row.getObject("folder_id", UUID.class),
                        row.getObject("version_id", UUID.class), row.getObject("version_no", Integer.class),
                        row.getString("parse_status"), row.getLong("row_version")),
                row.getInt("classification_level"), row.getString("acl_origin"),
                row.getObject("updated_at", OffsetDateTime.class),
                new DocumentLibraryCursor(row.getObject("id", UUID.class), row.getObject("sort_at", OffsetDateTime.class))));
    }

    @Override
    public List<FolderEntry> folders(UUID organization, UUID department, UUID parent, UUID after, int limit,
                                     ReadAccess read, ReadAccess manage) {
        var readable = readableBy("f.id", read);
        var parameters = new HashMap<String, Object>(readable.parameters());
        String manageable = "false";
        if (manage != null) {
            var condition = readableBy("f.id", manage);
            parameters.putAll(condition.parameters());
            manageable = condition.sql();
        }
        parameters.put("org", organization);
        parameters.put("dept", department);
        parameters.put("parent", parent);
        parameters.put("after", after);
        parameters.put("limit", limit);
        return queryList("""
                select f.id, f.name, f.owner_department_id, f.parent_id, p.row_version,
                       coalesce(""" + manageable + """
                , false) as manage
                  from intake.document_folders f
                  join iam.resource_policies p on p.resource_id = f.id and p.organization_id = f.organization_id
                 where f.organization_id = :org and f.owner_department_id = :dept and f.archived_at is null
                   and f.parent_id is not distinct from cast(:parent as uuid)
                   and (cast(:after as uuid) is null or f.id > :after)
                   and""" + readable.sql() + """
                 order by f.id limit :limit
                """, parameters, (row, index) -> new FolderEntry(
                new FolderSummary(row.getObject("id", UUID.class), row.getString("name"),
                        row.getObject("owner_department_id", UUID.class), row.getObject("parent_id", UUID.class)),
                row.getLong("row_version"), row.getBoolean("manage")));
    }
}
