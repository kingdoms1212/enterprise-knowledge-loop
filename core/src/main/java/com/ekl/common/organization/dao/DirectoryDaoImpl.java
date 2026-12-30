// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 긴급 접근·부서 승계에 있던 주체·부서 쓰기를 모음
package com.ekl.common.organization.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.organization.Principal;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.QueryPage;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.SearchCondition;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DirectoryDaoImpl extends BaseDao<Principal> implements DirectoryDao {
    private final JdbcClient jdbc;

    DirectoryDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("iam.principals", Principal.class).open().version(null).owns("iam.departments"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<UUID> departmentPrincipal(UUID organization, UUID department) {
        return findBySearch(ReadAccess.organization(organization), Query.<Principal>all()
                .where(SearchCondition.equalTo("kind", "DEPARTMENT"))
                .where(SearchCondition.equalTo("department_id", department)).page(QueryPage.first(1)))
                .stream().findFirst().map(Principal::id);
    }

    @Override
    public UUID ensureDepartmentPrincipal(UUID organization, UUID department) {
        return departmentPrincipal(organization, department).orElseGet(() -> insertReturning(
                Values.of("organization_id", organization).and("kind", "DEPARTMENT").and("department_id", department),
                "id", UUID.class));
    }

    @Override
    public UUID userPrincipal(UUID organization, UUID account) {
        // [고유 SQL] 다른 표에서 골라 넣음(insert-select)
        jdbc.sql("""
                insert into iam.principals (organization_id, kind, user_id, person_id)
                select u.organization_id, 'USER', u.id, u.person_id from iam.users u
                 where u.id = :id and u.organization_id = :org
                   and not exists (select 1 from iam.principals p where p.kind = 'USER' and p.user_id = u.id)
                """).param("id", account).param("org", organization).update();
        return jdbc.sql("select id from iam.principals where kind = 'USER' and user_id = :id and organization_id = :org")
                .param("id", account).param("org", organization).query(UUID.class).single();
    }

    @Override
    public void closeDepartment(UUID organization, UUID department) {
        // [고유 SQL] SQL 함수로 값을 계산
        jdbc.sql("""
                update iam.departments set active = false, valid_to = statement_timestamp() where organization_id = :org and id = :source
                """).param("org", organization).param("source", department).update();
    }

    @Override
    public boolean setDuty(UUID organization, UUID department, String duty) {
        // [고유 SQL] 같음이 아닌 조건(목록·범위·부정)
        return jdbc.sql("update iam.departments set duty = :duty where id = :id and organization_id = :org and active")
                .param("duty", duty).param("id", department).param("org", organization).update() == 1;
    }
}
