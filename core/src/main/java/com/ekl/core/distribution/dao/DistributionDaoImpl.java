// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
package com.ekl.core.distribution.dao;

import java.util.Optional;

import com.ekl.framework.dao.ReadScope;
import com.ekl.core.distribution.DistributionSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DistributionDaoImpl extends BaseDao<DistributionSummary> implements DistributionDao {
    DistributionDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("distribution.distributions", DistributionSummary.class).secured("version_id"));
    }

    /** A version can have several distributions: the latest one under the decision. */
    @Override
    public Optional<DistributionSummary> findReadable(ReadScope scope) {
        if (scope == null) return Optional.empty();
        var condition = scope.condition("t.version_id");
        var parameters = new java.util.HashMap<String, Object>(condition.parameters());
        parameters.put("resourceId", scope.resourceId());
        return queryOne("""
                select t.id, t.version_id, t.state, t.acknowledgement_required
                  from distribution.distributions t
                 where t.version_id = :resourceId and """ + condition.sql() + """
                 order by t.created_at desc, t.id
                 limit 1
                """, parameters, rowMapper());
    }
}
