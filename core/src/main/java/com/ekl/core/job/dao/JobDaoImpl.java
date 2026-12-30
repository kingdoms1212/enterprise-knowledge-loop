// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S091] 2026-12-30 표 소유: 대기열 조회만 하는 QueryDao(대기열 쓰기는 OutboxDao)
package com.ekl.core.job.dao;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.JobSummary;
import com.ekl.framework.dao.QueryDao;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JobDaoImpl extends QueryDao implements JobDao {
    private static final String SQL = """
            select event_id, aggregate_id, event_type, state, attempts
              from ops.outbox
             where aggregate_id = :aggregateId and event_id = :eventId
            """;

    JobDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<JobSummary> findOutboxJob(UUID aggregateId, UUID eventId) {
        var parameters = Map.of("aggregateId", aggregateId, "eventId", eventId);
        return queryOne(SQL, parameters, (row, index) -> new JobSummary(row.getObject("event_id", UUID.class), row.getObject("aggregate_id", UUID.class),
                row.getString("event_type"), row.getString("state"), row.getInt("attempts")));
    }
}
