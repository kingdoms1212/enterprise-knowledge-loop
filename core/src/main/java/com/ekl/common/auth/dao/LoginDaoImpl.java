// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.common.auth.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class LoginDaoImpl extends BaseDao<LoginDaoImpl.AttemptRow> implements LoginDao {
    /** Failed sign-ins per subject (no id or row version: one row per organization and subject hash). */
    record AttemptRow(UUID organizationId, int failures, java.time.OffsetDateTime lockedUntil) {
    }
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
    private final JdbcClient jdbc;

    LoginDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("iam.login_attempts", AttemptRow.class).open().id(null).version(null));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Credential> findLocalCredential(UUID organizationId, String employeeNumber) {
        return jdbc.sql("""
                select u.organization_id, u.id, e.id as employment_id, u.auth_version, c.password_hash
                  from iam.users u
                """ + VALID_IDENTITY + """
                  join iam.account_credentials c on c.account_id = u.id and c.credential_type = 'LOCAL_PASSWORD'
                 where u.organization_id = :organizationId and u.active and u.deactivated_at is null
                   and e.employee_no = :employeeNumber and u.login = e.employee_no
                """)
                .param("organizationId", organizationId)
                .param("employeeNumber", employeeNumber)
                .query((row, index) -> new Credential(new LoginIdentity(row.getObject("organization_id", UUID.class),
                        row.getObject("id", UUID.class), row.getObject("employment_id", UUID.class),
                        row.getLong("auth_version")), row.getString("password_hash")))
                .optional();
    }

    @Override
    public Optional<SessionContext> validContext(UUID accountId, UUID employmentId, long authVersion, UUID assignmentId) {
        // The session tables are gone (sessions are in Redis): only the identity and assignment rules are checked.
        return jdbc.sql("""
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
        return jdbc.sql("""
                select distinct u.id from iam.assignments a
                  join iam.employments e on e.id = a.employment_id
                  join iam.users u on u.organization_id = e.organization_id and u.person_id = e.person_id
                 where a.department_id = :department
                """).param("department", departmentId).query(UUID.class).list();
    }

    @Override
    public boolean locked(UUID organizationId, byte[] subject) {
        return jdbc.sql("""
                select exists (select 1 from iam.login_attempts where organization_id = :org and subject_hash = :subject
                                 and locked_until > now())
                """).param("org", organizationId).param("subject", subject).query(Boolean.class).single();
    }

    @Override
    public void recordFailure(UUID organizationId, byte[] subject, int maxFailures, long windowSeconds, long lockSeconds) {
        jdbc.sql("""
                insert into iam.login_attempts (organization_id, subject_hash, failures, first_failed_at)
                select :org, :subject, 1, now() where exists (select 1 from iam.organizations where id = :org)
                on conflict (organization_id, subject_hash) do update set
                    failures = case when iam.login_attempts.first_failed_at < now() - make_interval(secs => :window)
                                    then 1 else iam.login_attempts.failures + 1 end,
                    first_failed_at = case when iam.login_attempts.first_failed_at < now() - make_interval(secs => :window)
                                           then now() else iam.login_attempts.first_failed_at end,
                    updated_at = now()
                """).param("org", organizationId).param("subject", subject).param("window", windowSeconds).update();
        jdbc.sql("""
                update iam.login_attempts set locked_until = now() + make_interval(secs => :lock), failures = 0,
                    first_failed_at = null, updated_at = now()
                 where organization_id = :org and subject_hash = :subject and failures >= :max
                """).param("org", organizationId).param("subject", subject).param("max", maxFailures)
                .param("lock", lockSeconds).update();
    }

    @Override
    public void clearFailures(UUID organizationId, byte[] subject) {
        jdbc.sql("delete from iam.login_attempts where organization_id = :org and subject_hash = :subject")
                .param("org", organizationId).param("subject", subject).update();
    }
}
