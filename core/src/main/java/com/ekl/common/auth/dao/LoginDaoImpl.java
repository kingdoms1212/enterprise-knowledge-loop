// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 로그인 실패 표의 소유 DAO(계정 조회는 AccountQueryDao), 잠금 확인은 Base 조건 검색
package com.ekl.common.auth.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.LoginIdentity;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.SearchCondition;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import com.ekl.common.auth.LoginAttempt;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
/** The owner of failed sign-in counts ({@code iam.login_attempts}). */
class LoginDaoImpl extends BaseDao<LoginAttempt> implements LoginDao {
    private final JdbcClient jdbc;

    LoginDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("iam.login_attempts", LoginAttempt.class).open().id(null).version(null));
        this.jdbc = jdbc;
    }

    @Override
    public boolean locked(UUID organizationId, byte[] subject) {
        return countBySearch(ReadAccess.organization(organizationId), Query.<LoginAttempt>all()
                .where(SearchCondition.equalTo("subject_hash", subject))
                .where(SearchCondition.afterNow("locked_until"))) > 0;
    }

    @Override
    public void recordFailure(UUID organizationId, byte[] subject, int maxFailures, long windowSeconds, long lockSeconds) {
        // [고유 SQL] 다른 표에서 골라 넣음(insert-select)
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
        // [고유 SQL] SQL 함수로 값을 계산
        jdbc.sql("""
                update iam.login_attempts set locked_until = now() + make_interval(secs => :lock), failures = 0,
                    first_failed_at = null, updated_at = now()
                 where organization_id = :org and subject_hash = :subject and failures >= :max
                """).param("org", organizationId).param("subject", subject).param("max", maxFailures)
                .param("lock", lockSeconds).update();
    }

    @Override
    public void clearFailures(UUID organizationId, byte[] subject) {
        deleteWhere(Values.of("organization_id", organizationId)
                .and("subject_hash", subject));
    }
}
