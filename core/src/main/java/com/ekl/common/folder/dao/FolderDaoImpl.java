// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: FolderCommandDao를 합쳐 폴더 표의 유일한 쓰기 DAO로(정책 행 갱신은 AclDao)
package com.ekl.common.folder.dao;

import com.ekl.common.folder.LockedFolder;
import com.ekl.common.folder.FolderSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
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
        jdbc.sql("""
                insert into intake.document_folders
                  (id, organization_id, owner_department_id, parent_id, name, created_by)
                values (:id, :org, :dept, :parent, :name, :actor)
                """).param("id", id).param("org", organization).param("dept", department)
                .param("parent", parent).param("name", name).param("actor", actor).update();
    }

    @Override
    public void rename(UUID id, String name) {
        jdbc.sql("update intake.document_folders set name = :name where id = :id")
                .param("name", name).param("id", id).update();
    }

    @Override
    public boolean archiveEmpty(UUID id, UUID actor) {
        return jdbc.sql("""
                update intake.document_folders f set archived_at = now(), archived_by = :actor
                 where f.id = :id and not exists (select 1 from intake.document_folders child
                     where child.parent_id = f.id and child.archived_at is null)
                   and not exists (select 1 from intake.documents d where d.folder_id = f.id and d.disposed_at is null)
                """).param("id", id).param("actor", actor).update() == 1;
    }

    @Override
    public void move(UUID id, UUID parent) {
        jdbc.sql("update intake.document_folders set parent_id = :parent where id = :id")
                .param("parent", parent).param("id", id).update();
    }

    @Override
    public void deferTreeChecks(boolean deferred) {
        jdbc.sql("set constraints intake.document_folders_parent_fk, intake.documents_folder_fk "
                + (deferred ? "deferred" : "immediate")).update();
    }

    @Override
    public void transferBySuccession(UUID event, UUID successor) {
        jdbc.sql("""
                update intake.document_folders f set owner_department_id = :successor
                from iam.succession_items item where item.event_id = :event and item.resource_id = f.id and item.state = 'RESOLVED'
                """).param("successor", successor).param("event", event).update();
    }
}
