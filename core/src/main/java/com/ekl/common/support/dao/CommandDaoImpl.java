// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.common.support.dao;

import java.sql.SQLException;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import com.ekl.core.job.JobSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
class CommandDaoImpl extends BaseDao<JobSummary> implements CommandDao {
    private final JdbcClient jdbc;
    private final String lockTimeout;

    CommandDaoImpl(JdbcClient jdbc, @Value("${ekl.gate.lock-timeout:5s}") String lockTimeout) {
        super(jdbc, Table.of("ops.outbox", JobSummary.class).open().organization(null).id("event_id").version(null));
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
            var failure = new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            failure.getBody().setProperty("code", "ORGANIZATION_BUSY");
            throw failure;
        }
        jdbc.sql("select set_config('lock_timeout', :timeout, true)").param("timeout", previous)
                .query(String.class).single();
    }

    @Override
    public void bumpPolicyEpoch(UUID organization) {
        jdbc.sql("""
                insert into iam.policy_epoch (organization_id) values (:org)
                on conflict (organization_id) do update set revision = iam.policy_epoch.revision + 1,
                    updated_at = now()
                """).param("org", organization).update();
    }

    @Override
    public UUID enqueue(String aggregateType, UUID aggregateId, long revision, String event, UUID actor, UUID version) {
        return jdbc.sql("""
                insert into ops.outbox (aggregate_type, aggregate_id, aggregate_revision, event_type, payload)
                values (:type, :id, :revision, :event, jsonb_strip_nulls(jsonb_build_object(
                    'actor_id', cast(:actor as uuid), 'version_id', cast(:version as uuid))))
                returning event_id
                """).param("type", aggregateType).param("id", aggregateId).param("revision", revision)
                .param("event", event).param("actor", actor).param("version", version).query(UUID.class).single();
    }

    @Override
    public boolean claim(SessionContext session, String operation, String key, byte[] hash) {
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
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
    }

    @Override
    public void complete(SessionContext session, String operation, String key, int status, CommandResult result) {
        jdbc.sql("""
                update ops.idempotency_keys set state = 'COMPLETED', response_status = :status,
                       response_ref = jsonb_build_object('id', cast(:id as uuid), 'job_id', cast(:job as uuid),
                                                         'row_version', cast(:revision as bigint))
                 where actor_id = :actor and operation = :operation and idem_key = :key and state = 'IN_PROGRESS'
                """).param("actor", session.accountId()).param("operation", operation).param("key", key)
                .param("status", status).param("id", result.id()).param("job", result.jobId())
                .param("revision", result.rowVersion()).update();
    }
}
