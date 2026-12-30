// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S073] 2026-12-28 AI 초안 원안: 작업 임대, 이슈 기록 자료, AI 결과 기록과 초안 출처
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 이슈 지식화 자료 조회만 하는 QueryDao(이슈·결과는 IssueDao, 출처는 KnowledgeDao, 대기열은 OutboxDao)
package com.ekl.core.knowledge.dao;

import com.ekl.core.knowledge.IssueKnowledgeMaterial;
import com.ekl.common.support.RequestedDraft;
import java.util.Optional;
import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.framework.dao.QueryDao;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IssueKnowledgeDaoImpl extends QueryDao implements IssueKnowledgeDao {

    /** Long enough for one model call (55 s deadline) and the two short transactions around it. */
    private static final String LEASE = "120 seconds";

    IssueKnowledgeDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<NewKnowledge.Created> draft(UUID id) {
        return sql("""
                select v.knowledge_id, v.id from knowledge.issue_draft_origins origin
                  join knowledge.knowledge_versions v on v.id = origin.version_id where origin.issue_id = :id
                """).param("id", id).query((r, i) -> new NewKnowledge.Created(r.getObject(1, UUID.class),
                        r.getObject(2, UUID.class))).optional();
    }

    @Override
    public IssueKnowledgeMaterial material(UUID issue, UUID decision) {
        return sql("""
                select i.clean_title, i.clean_text, d.decision, d.reason
                  from casework.issues i left join casework.human_decisions d on d.id = :decision and d.issue_id = i.id
                 where i.id = :issue
                """).param("issue", issue).param("decision", decision).query((r, i) -> new IssueKnowledgeMaterial(
                        r.getString(1), r.getString(2), r.getString(3), r.getString(4))).single();
    }

    @Override
    public Optional<UUID> organization(UUID issueId) {
        return sql("select organization_id from casework.issues where id = :id").param("id", issueId)
                .query(UUID.class).optional();
    }

    @Override
    public Optional<SessionContext> handlerSession(UUID organization, UUID department, UUID handler) {
        return sql("""
                select u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.users u
                  join iam.employments e on e.person_id = u.person_id and e.organization_id = u.organization_id
                  join iam.assignments a on a.employment_id = e.id and a.organization_id = e.organization_id
                 where u.id = :handler and u.organization_id = :org and u.active and u.deactivated_at is null
                   and a.department_id = :dept and a.status = 'ACTIVE' and a.valid_from <= statement_timestamp()
                   and (a.valid_to is null or a.valid_to > statement_timestamp()) and e.status = 'ACTIVE'
                   and e.valid_from <= statement_timestamp() and (e.valid_to is null or e.valid_to > statement_timestamp())
                 order by (a.assignment_type = 'PRIMARY') desc, a.id limit 1
                """).param("handler", handler).param("org", organization).param("dept", department)
                .query((row, index) -> new SessionContext(organization, row.getObject(1, UUID.class),
                        row.getObject(2, UUID.class), row.getString(3), row.getString(4), row.getObject(5, UUID.class), 0))
                .optional();
    }

}
