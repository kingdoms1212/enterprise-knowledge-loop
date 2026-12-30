// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 업무 DAO마다 흩어져 있던 사람·배치 조회를 모은 QueryDao
package com.ekl.common.organization.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.QueryDao;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DirectoryQueryDaoImpl extends QueryDao implements DirectoryQueryDao {
    DirectoryQueryDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<Integer> assignmentClearance(UUID assignment) {
        return sql("""
                select e.clearance_level from iam.assignments a join iam.employments e on e.id = a.employment_id
                 where a.id = :id and e.clearance_level is not null
                """).param("id", assignment).query(Integer.class).optional();
    }

    @Override
    public Optional<Integer> accountClearance(UUID organization, UUID account) {
        return sql("""
                select max(e.clearance_level) from iam.users u
                  join iam.employments e on e.person_id = u.person_id and e.organization_id = u.organization_id
                 where u.id = :id and u.organization_id = :org and e.status = 'ACTIVE'
                   and e.valid_from <= now() and (e.valid_to is null or e.valid_to > now())
                """).param("id", account).param("org", organization).query(Integer.class).optional();
    }
}
