// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: FolderCommandDao를 합쳐 폴더 표의 유일한 쓰기 DAO로(정책 행 갱신은 AclDao)
package com.ekl.common.folder.dao;

import com.ekl.common.folder.LockedFolder;
import com.ekl.common.folder.FolderSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import java.util.UUID;

@Repository
class FolderDaoImpl extends BaseDao<FolderSummary> implements FolderDao {
    private final JdbcClient jdbc;

    FolderDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("intake.document_folders", FolderSummary.class).secured().liveWhenNull("archived_at"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LockedFolder> lock(UUID organization, UUID folder) {
        return jdbc.sql("""
                select f.owner_department_id, p.row_version from intake.document_folders f
                join iam.resource_policies p on p.resource_id = f.id and p.organization_id = f.organization_id
                where f.organization_id = :org and f.id = :id and f.archived_at is null
                for update of f, p
                """).param("org", organization).param("id", folder)
                .query((row, index) -> new LockedFolder(row.getObject(1, UUID.class), row.getLong(2))).optional();
    }

    @Override
    public void add(UUID organization, UUID id, UUID department, UUID parent, String name, UUID actor) {
        insert(Values.of()
                .orNull("id", id)
                .orNull("organization_id", organization)
                .orNull("owner_department_id", department)
                .orNull("parent_id", parent)
                .orNull("name", name)
                .orNull("created_by", actor));
    }

    @Override
    public void rename(UUID id, String name) {
        updateWhere(Values.of("name", name), Values.of("id", id));
    }

    @Override
    public boolean archiveEmpty(UUID id, UUID actor) {
        // [고유 SQL] 다른 표와 엮어 고침(update-from)
        return jdbc.sql("""
                update intake.document_folders f set archived_at = now(), archived_by = :actor
                 where f.id = :id and not exists (select 1 from intake.document_folders child
                     where child.parent_id = f.id and child.archived_at is null)
                   and not exists (select 1 from intake.documents d where d.folder_id = f.id and d.disposed_at is null)
                """).param("id", id).param("actor", actor).update() == 1;
    }

    @Override
    public void move(UUID id, UUID parent) {
        updateWhere(Values.of("parent_id", parent), Values.of("id", id));
    }

    @Override
    public void deferTreeChecks(boolean deferred) {
        jdbc.sql("set constraints intake.document_folders_parent_fk, intake.documents_folder_fk "
                + (deferred ? "deferred" : "immediate")).update();
    }

    @Override
    public void transferBySuccession(UUID event, UUID successor) {
        // [고유 SQL] 다른 표와 엮어 고침(update-from)
        jdbc.sql("""
                update intake.document_folders f set owner_department_id = :successor
                from iam.succession_items item where item.event_id = :event and item.resource_id = f.id and item.state = 'RESOLVED'
                """).param("successor", successor).param("event", event).update();
    }
}
