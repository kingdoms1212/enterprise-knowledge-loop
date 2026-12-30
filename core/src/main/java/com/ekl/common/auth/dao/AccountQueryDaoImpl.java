// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: LoginDao에서 계정·배치 조회를 떼어 낸 QueryDao
package com.ekl.common.auth.dao;

import com.ekl.common.auth.AccountCredential;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.dao.QueryDao;
import com.ekl.framework.session.SessionContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class AccountQueryDaoImpl extends QueryDao implements AccountQueryDao {
    private static final String VALID_IDENTITY = """
            join iam.persons p on p.id = u.person_id and p.status = 'ACTIVE'
            join iam.organizations o on o.id = u.organization_id and o.active
            join iam.employments e on e.organization_id = u.organization_id and e.person_id = p.id
                                  and e.status = 'ACTIVE' and e.valid_from <= now()
                                  and (e.valid_to is null or e.valid_to > now())
            """;
    private static final String VALID_ASSIGNMENT = """
            select a.id, a.employment_id
              from iam.assignments a
              join iam.departments d on d.id = a.department_id and d.organization_id = a.organization_id
             where a.status = 'ACTIVE' and a.valid_from <= now() and (a.valid_to is null or a.valid_to > now())
               and d.active and d.valid_from <= now() and (d.valid_to is null or d.valid_to > now())
            """;
    AccountQueryDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<AccountCredential> findLocalCredential(UUID organizationId, String employeeNumber) {
        return sql("""
                select u.organization_id, u.id, e.id as employment_id, u.auth_version, c.password_hash
                  from iam.users u
                """ + VALID_IDENTITY + """
                  join iam.account_credentials c on c.account_id = u.id and c.credential_type = 'LOCAL_PASSWORD'
                 where u.organization_id = :organizationId and u.active and u.deactivated_at is null
                   and e.employee_no = :employeeNumber and u.login = e.employee_no
                """)
                .param("organizationId", organizationId)
                .param("employeeNumber", employeeNumber)
                .query((row, index) -> new AccountCredential(new LoginIdentity(row.getObject("organization_id", UUID.class),
                        row.getObject("id", UUID.class), row.getObject("employment_id", UUID.class),
                        row.getLong("auth_version")), row.getString("password_hash")))
                .optional();
    }

    @Override
    public Optional<SessionContext> validContext(UUID accountId, UUID employmentId, long authVersion, UUID assignmentId) {
        // The session tables are gone (sessions are in Redis): only the identity and assignment rules are checked.
        return sql("""
                select u.organization_id, u.id, e.id as employment_id, e.employee_no, u.display_name,
                       a.id as assignment_id
                  from iam.users u
                """ + VALID_IDENTITY + """
                  left join (
                """ + VALID_ASSIGNMENT + """
                  ) a on a.id = :assignmentId and a.employment_id = e.id
                 where u.id = :accountId and e.id = :employmentId and u.auth_version = :authVersion
                   and u.active and u.deactivated_at is null
                """)
                .param("accountId", accountId)
                .param("employmentId", employmentId)
                .param("authVersion", authVersion)
                .param("assignmentId", assignmentId)
                .query((row, index) -> new SessionContext(row.getObject("organization_id", UUID.class),
                        row.getObject("id", UUID.class), row.getObject("employment_id", UUID.class),
                        row.getString("employee_no"), row.getString("display_name"),
                        row.getObject("assignment_id", UUID.class), 0))
                .optional();
    }

    @Override
    public java.util.List<UUID> accountsAssignedTo(UUID departmentId) {
        return sql("""
                select distinct u.id from iam.assignments a
                  join iam.employments e on e.id = a.employment_id
                  join iam.users u on u.organization_id = e.organization_id and u.person_id = e.person_id
                 where a.department_id = :department
                """).param("department", departmentId).query(UUID.class).list();
    }
}
