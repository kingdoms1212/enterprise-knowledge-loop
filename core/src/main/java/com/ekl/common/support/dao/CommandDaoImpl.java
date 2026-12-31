// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 중복 방지 키와 권한 세대 표의 유일한 쓰기 DAO, 작업 대기열 넣기는 OutboxDao로
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S106] 2027-01-01 시험에서만 쓰던 읽기 메서드 지움
// [S106] 2027-01-01 멱등 키 완료 기록을 Base 수정(updateWhere·json)으로, 시험에서만 쓰던 조회 지움
package com.ekl.common.support.dao;

import java.sql.SQLException;
import java.util.UUID;

import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.exception.UnavailableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;

import com.ekl.common.support.IdempotencyKey;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
/**
 * The search-eligibility gate and work locks (advisory, no table), the organization's policy epoch and the
 * idempotency keys of commands. Owner of {@code ops.idempotency_keys} and {@code iam.policy_epoch}.
 */
class CommandDaoImpl extends BaseDao<IdempotencyKey> implements CommandDao {
    private final JdbcClient jdbc;
    private final String lockTimeout;

    CommandDaoImpl(JdbcClient jdbc, @Value("${ekl.gate.lock-timeout:5s}") String lockTimeout) {
        super(jdbc, Table.of("ops.idempotency_keys", IdempotencyKey.class).open().organization(null).id(null).version(null)
                .owns("iam.policy_epoch"));
        this.jdbc = jdbc;
        this.lockTimeout = lockTimeout;
    }

    /**
     * Search-eligibility gate (design 6.4.8): exclusive for permission, publication and pipeline changes. Writers
     * also take the work lock first so the lock order is always work then gate.
     */
    @Override
    public void lockOrganization(UUID organization) {
        lockWork(organization);
        acquire("select pg_advisory_xact_lock(hashtextextended(cast(:org as text), 0))", organization);
    }

    @Override
    public void lockOrganizationForQuery(UUID organization) {
        acquire("select pg_advisory_xact_lock_shared(hashtextextended(cast(:org as text), 0))", organization);
    }

    @Override
    public void lockWork(UUID organization) {
        acquire("select pg_advisory_xact_lock(hashtextextended(cast(:org as text) || ':work', 0))", organization);
    }

    private void acquire(String sql, UUID organization) {
        var previous = jdbc.sql("select current_setting('lock_timeout')").query(String.class).single();
        jdbc.sql("select set_config('lock_timeout', :timeout, true)").param("timeout", lockTimeout)
                .query(String.class).single();
        try {
            jdbc.sql(sql).param("org", organization).query((row, index) -> true).single();
        } catch (DataAccessException error) {
            if (!(NestedExceptionUtils.getMostSpecificCause(error) instanceof SQLException cause)
                    || !"55P03".equals(cause.getSQLState())) {
                throw error;
            }
            var failure = new UnavailableException();
            failure.code(ErrorCode.ORGANIZATION_BUSY);
            throw failure;
        }
        jdbc.sql("select set_config('lock_timeout', :timeout, true)").param("timeout", previous)
                .query(String.class).single();
    }

    @Override
    public void bumpPolicyEpoch(UUID organization) {
        // [고유 SQL] 충돌 때 저장된 값으로 계산해 고침(계산 upsert)
        jdbc.sql("""
                insert into iam.policy_epoch (organization_id) values (:org)
                on conflict (organization_id) do update set revision = iam.policy_epoch.revision + 1,
                    updated_at = now()
                """).param("org", organization).update();
    }

    @Override
    public boolean claim(SessionContext session, String operation, String key, byte[] hash) {
        // [고유 SQL] 충돌 때 저장된 값으로 계산해 고침(계산 upsert)
        return jdbc.sql("""
                insert into ops.idempotency_keys (actor_id, operation, idem_key, request_hash, state, expires_at)
                values (:actor, :operation, :key, :hash, 'IN_PROGRESS', now() + interval '24 hours')
                on conflict (actor_id, operation, idem_key) do update
                   set request_hash = excluded.request_hash, state = 'IN_PROGRESS', response_status = null,
                       response_ref = null, created_at = now(), expires_at = excluded.expires_at
                 where ops.idempotency_keys.expires_at <= now()
                """).param("actor", session.accountId()).param("operation", operation)
                .param("key", key).param("hash", hash).update() == 1;
    }

    @Override
    public CommandResult replay(SessionContext session, String operation, String key, byte[] hash) {
        return jdbc.sql("""
                select (response_ref ->> 'id')::uuid as id, (response_ref ->> 'job_id')::uuid as job_id,
                       (response_ref ->> 'row_version')::bigint as row_version
                  from ops.idempotency_keys
                 where actor_id = :actor and operation = :operation and idem_key = :key
                   and request_hash = :hash and state = 'COMPLETED' and expires_at > now()
                """).param("actor", session.accountId()).param("operation", operation)
                .param("key", key).param("hash", hash)
                .query((row, index) -> new CommandResult(row.getObject("id", UUID.class),
                        row.getObject("job_id", UUID.class), row.getObject("row_version", Long.class)))
                .optional().orElseThrow(() -> new ConflictException());
    }

    @Override
    public void complete(SessionContext session, String operation, String key, int status, CommandResult result) {
        updateWhere(Values.of("state", "COMPLETED").and("response_status", status).json("response_ref", "{\"id\":"
                        + text(result.id()) + ",\"job_id\":" + text(result.jobId()) + ",\"row_version\":"
                        + result.rowVersion() + "}"),
                Values.of("actor_id", session.accountId()).and("operation", operation).and("idem_key", key)
                        .and("state", "IN_PROGRESS"));
    }

    /** A UUID as a JSON value (null stays null), as jsonb_build_object wrote it. */
    private static String text(UUID value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
