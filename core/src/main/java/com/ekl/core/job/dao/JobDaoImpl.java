// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao) 상속
package com.ekl.core.job.dao;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.JobSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JobDaoImpl extends BaseDao<JobSummary> implements JobDao {
    private static final String SQL = """
            select event_id, aggregate_id, event_type, state, attempts
              from ops.outbox
             where aggregate_id = :aggregateId and event_id = :eventId
            """;

    JobDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("ops.outbox", JobSummary.class).open().organization(null).id("event_id").version(null));
    }

    @Override
    public Optional<JobSummary> findOutboxJob(UUID aggregateId, UUID eventId) {
        var parameters = Map.of("aggregateId", aggregateId, "eventId", eventId);
        return queryOne(SQL, parameters, (row, index) -> new JobSummary(row.getObject("event_id", UUID.class), row.getObject("aggregate_id", UUID.class),
                row.getString("event_type"), row.getString("state"), row.getInt("attempts")));
    }
}
