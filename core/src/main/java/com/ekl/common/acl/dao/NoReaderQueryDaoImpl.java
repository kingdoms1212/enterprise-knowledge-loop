// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: NoReaderDao에서 조회만 떼어 낸 QueryDao
package com.ekl.common.acl.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.QueryDao;
import com.ekl.framework.session.SessionContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class NoReaderQueryDaoImpl extends QueryDao implements NoReaderQueryDao {
    NoReaderQueryDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public List<UUID> organizations() {
        return sql("select id from iam.organizations order by id").query(UUID.class).list();
    }

    @Override
    public List<UUID> documents(UUID organization) {
        return sql("""
                select d.id from intake.documents d join iam.resource_policies p on p.resource_id = d.id
                 where p.organization_id = :org and d.disposed_at is null and not p.blocked
                 order by d.id
                """).param("org", organization).query(UUID.class).list();
    }

    @Override
    public Optional<Integer> classification(UUID organization, UUID resource) {
        return sql("""
                select p.classification_level from iam.resource_policies p
                  join intake.documents d on d.id = p.resource_id
                 where p.organization_id = :org and p.resource_id = :id and d.disposed_at is null and not p.blocked
                   and p.classification_level is not null
                """).param("org", organization).param("id", resource).query(Integer.class).optional();
    }

    @Override
    public List<SessionContext> candidateReaders(UUID organization, int classification) {
        return sql("""
                select distinct u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.assignments a
                  join iam.employments e on e.id = a.employment_id and e.organization_id = a.organization_id
                  join iam.users u on u.person_id = e.person_id and u.organization_id = e.organization_id
                  join iam.departments dep on dep.id = a.department_id
                  join iam.role_bindings rb on rb.assignment_id = a.id and rb.status = 'ACTIVE'
                       and rb.valid_from <= now() and (rb.valid_to is null or rb.valid_to > now())
                  join iam.role_permissions rp on rp.role_id = rb.role_id and rp.permission_code = 'READ'
                 where a.organization_id = :org and u.active and u.deactivated_at is null
                   and a.status = 'ACTIVE' and a.valid_from <= now() and (a.valid_to is null or a.valid_to > now())
                   and e.status = 'ACTIVE' and e.valid_from <= now() and (e.valid_to is null or e.valid_to > now())
                   and dep.active and e.clearance_level >= :level
                 order by a.id
                """).param("org", organization).param("level", classification)
                .query((rs, i) -> new SessionContext(organization, rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), 0L)).list();
    }

    @Override
    public boolean disposed(UUID resource) {
        return sql("select exists (select 1 from intake.documents where id = :id and disposed_at is not null)")
                .param("id", resource).query(Boolean.class).single();
    }

    @Override
    public Optional<String> title(UUID resource) {
        return sql("select title from intake.documents where id = :id").param("id", resource)
                .query(String.class).optional();
    }
}
