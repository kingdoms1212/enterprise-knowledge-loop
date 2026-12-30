// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 작업을 임대로 잡고(모델을 기다리는 동안 잠금 없이) LLM 분류 제안·후보·결과 저장
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: AI 분석 결과 표의 소유 DAO(이슈 상태는 IssueDao, 대기열은 OutboxDao)
package com.ekl.core.issue.dao;

import com.ekl.core.issue.IssueIntakeJobReference;
import com.ekl.core.issue.IssueIntakeJobDepartment;
import com.ekl.core.issue.IssueIntakeJobAnalysis;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.issue.AiAnalysis;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import com.ekl.common.support.OutboxLease;

@Repository
/** The owner of AI analysis results; the voice intake job and the knowledge draft job both write them here. */
class IssueIntakeJobDaoImpl extends BaseDao<AiAnalysis> implements IssueIntakeJobDao {
    /** Longer than one model call (55 s) plus the wait for a generation slot. */
    private final JdbcClient jdbc;

    IssueIntakeJobDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("casework.ai_analyses", AiAnalysis.class).open().organization(null).version(null));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> activeTriagePrompt(UUID organization) {
        return jdbc.sql("""
                select prompt_id from ops.triage_prompt_activations where organization_id = :org
                 order by created_at desc, id desc limit 1
                """).param("org", organization).query((rs, i) -> Optional.ofNullable(rs.getString(1))).optional()
                .flatMap(prompt -> prompt); // [S075] a RULES row has no prompt: the keyword rule
    }

    @Override
    public List<IssueIntakeJobDepartment> departments(UUID organization, int limit) {
        return jdbc.sql("""
                select id, name, duty from iam.departments where organization_id = :org and active
                 order by name, id limit :limit
                """).param("org", organization).param("limit", limit)
                .query((rs, i) -> new IssueIntakeJobDepartment(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
    }

    /**
     * Published knowledge the whole organization may read (sharing ORGANIZATION, lowest classification, not blocked),
     * matched on any of the terms. A background job reads for nobody in particular, so it offers only what anyone in
     * the organization could open; the issue screen checks each one again against the reader.
     */
    @Override
    public List<IssueIntakeJobReference> referenceCandidates(UUID organization, List<String> terms, int limit) {
        if (terms.isEmpty()) return List.of();
        return jdbc.sql("""
                select v.id, k.title from knowledge.knowledge k
                  join knowledge.knowledge_versions v on v.id = k.active_version_id and v.state = 'PUBLISHED'
                  join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
                 where k.organization_id = :org and not p.blocked and p.sharing_scope = 'ORGANIZATION'
                   and p.classification_level <= 1
                   and (v.effective_from is null or v.effective_from <= statement_timestamp())
                   and (v.expires_at is null or v.expires_at > statement_timestamp())
                   and to_tsvector('simple', k.title || ' ' || left(v.body, 4000)) @@ to_tsquery('simple', :query)
                 order by ts_rank(to_tsvector('simple', k.title || ' ' || left(v.body, 4000)),
                                  to_tsquery('simple', :query)) desc, v.id
                 limit :limit
                """).param("org", organization).param("query", String.join(" | ", terms)).param("limit", limit)
                .query((rs, i) -> new IssueIntakeJobReference(rs.getObject(1, UUID.class), rs.getString(2))).list();
    }

    @Override
    public void analysis(OutboxLease event, IssueIntakeJobAnalysis analysis) {
        jdbc.sql("""
                insert into casework.ai_analyses (issue_id, task, status, output_json, model_version_id, prompt_version,
                                                  request_id, references_json, error_code)
                values (:issue, 'CLASSIFY', :status, cast(:output as jsonb),
                        (select id from ops.model_versions where role = 'GENERATION' and name = :model and approved
                          order by created_at desc limit 1),
                        :prompt, :request, cast(:references as jsonb), :error)
                """).param("issue", event.aggregateId()).param("status", analysis.status())
                .param("output", analysis.outputJson()).param("model", analysis.model())
                .param("prompt", analysis.promptVersion()).param("request", event.id())
                .param("references", analysis.referencesJson()).param("error", analysis.errorCode()).update();
    }

    @Override
    public UUID knowledgeDraftAnalysis(UUID issue, UUID request, String status, String outputJson, String model, String prompt,
                         String error) {
        return jdbc.sql("""
                insert into casework.ai_analyses (issue_id, task, status, output_json, model_version_id, prompt_version,
                                                  request_id, error_code)
                values (:issue, 'KNOWLEDGE_DRAFT', :status, cast(:output as jsonb),
                        (select id from ops.model_versions where role = 'GENERATION' and name = :model and approved
                          order by created_at desc limit 1),
                        :prompt, :request, :error) returning id
                """).param("issue", issue).param("status", status).param("output", outputJson).param("model", model)
                .param("prompt", prompt).param("request", request).param("error", error).query(UUID.class).single();
    }
}
