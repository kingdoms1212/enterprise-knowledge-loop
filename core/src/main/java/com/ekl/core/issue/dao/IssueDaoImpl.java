// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueSummary;
import com.ekl.framework.dao.BaseDao;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IssueDaoImpl extends BaseDao<IssueSummary> implements IssueDao {
    private static final String READ_SQL = """
            select c.id, c.title, c.state, c.close_type
               from casework.issues c
               join iam.resource_policies p on p.resource_id = c.id
              where c.id = :resourceId
                and p.organization_id = :organizationId
                and p.acl_id = :aclId
                and p.policy_revision = :policyRevision
                and not p.blocked
                and p.classification_level is not null
            """;

    IssueDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<IssueSummary> findReadable(ResourceReadScope scope) {
        return queryOne(READ_SQL, scope.sqlParameters(), (row, index) -> new IssueSummary(
                row.getObject("id", UUID.class), row.getString("title"), row.getString("state"), row.getString("close_type")));
    }
}
