// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 작업을 임대로 잡고(모델을 기다리는 동안 잠금 없이) LLM 분류 제안·후보·결과 저장
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.issue.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.issue.IssueSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IssueIntakeJobDaoImpl extends BaseDao<IssueSummary> implements IssueIntakeJobDao {
    /** Longer than one model call (55 s) plus the wait for a generation slot. */
    private static final String LEASE = "120 seconds";
    private final JdbcClient jdbc;

    IssueIntakeJobDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("casework.issues", IssueSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Event> claim() {
        var lease = UUID.randomUUID();
        return jdbc.sql("""
                with candidate as (
                    select event_id from ops.outbox
                     where aggregate_type = 'ISSUE' and event_type = 'VoiceIntakeRequested'
                       and ((state in ('PENDING', 'RETRY_WAIT') and available_at <= now())
                         or (state = 'RUNNING' and lease_until <= now()))
                     order by available_at, created_at, event_id limit 1 for update skip locked
                )
                update ops.outbox o set state = 'RUNNING', lease_owner = :lease,
                       lease_until = now() + cast(:duration as interval), attempts = least(o.attempts + 1, o.max_attempts)
                  from candidate c where o.event_id = c.event_id
                returning o.event_id, o.aggregate_id, o.attempts, o.max_attempts
                """).param("lease", lease.toString()).param("duration", LEASE)
                .query((rs, i) -> new Event(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), lease,
                        rs.getInt(3), rs.getInt(4))).optional();
    }

    @Override
    public boolean lockLease(Event event) {
        return jdbc.sql("""
                select event_id from ops.outbox
                 where event_id = :id and state = 'RUNNING' and lease_owner = :lease and lease_until > now()
                 for update
                """).param("id", event.id()).param("lease", event.lease().toString())
                .query(UUID.class).optional().isPresent();
    }

    @Override
    public Optional<Input> lockInput(Event event) {
        return jdbc.sql("""
                select v.organization_id, v.title, v.raw_blob_key, b.sha256, v.received_department_id, v.urgency_hint
                  from casework.issues v join intake.blobs b on b.blob_key = v.raw_blob_key
                 where v.id = :id and v.state in ('RECEIVED', 'CLEANING')
                   and b.state = 'ACTIVE' and b.zone = 'RAW_SENSITIVE'
                 for update of v
                """).param("id", event.voice()).query((rs, i) -> new Input(rs.getObject(1, UUID.class),
                        rs.getString(2), rs.getString(3), rs.getBytes(4), rs.getObject(5, UUID.class),
                        rs.getString(6))).optional();
    }

    @Override
    public boolean lockForSuggestion(Event event) {
        return jdbc.sql("""
                select id from casework.issues where id = :id and state = 'CLEANING' and pii_status = 'CLEANED'
                 for update
                """).param("id", event.voice()).query(UUID.class).optional().isPresent();
    }

    /** The version moves once, when the cleaned text first appears; a retried job writes the same text again. */
    @Override
    public void cleaned(Event event, String title, String body) {
        jdbc.sql("""
                update casework.issues set clean_title = :title, clean_text = :body, pii_status = 'CLEANED',
                    cleaning_config = 'voice-pattern-v1', state = 'CLEANING',
                    row_version = row_version + case when state = 'RECEIVED' then 1 else 0 end
                 where id = :id
                """).param("title", title).param("body", body).param("id", event.voice()).update();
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
    public List<Department> departments(UUID organization, int limit) {
        return jdbc.sql("""
                select id, name, duty from iam.departments where organization_id = :org and active
                 order by name, id limit :limit
                """).param("org", organization).param("limit", limit)
                .query((rs, i) -> new Department(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).list();
    }

    /**
     * Published knowledge the whole organization may read (sharing ORGANIZATION, lowest classification, not blocked),
     * matched on any of the terms. A background job reads for nobody in particular, so it offers only what anyone in
     * the organization could open; the issue screen checks each one again against the reader.
     */
    @Override
    public List<Reference> referenceCandidates(UUID organization, List<String> terms, int limit) {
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
                .query((rs, i) -> new Reference(rs.getObject(1, UUID.class), rs.getString(2))).list();
    }

    @Override
    public void analysis(Event event, Analysis analysis) {
        jdbc.sql("""
                insert into casework.ai_analyses (issue_id, task, status, output_json, model_version_id, prompt_version,
                                                  request_id, references_json, error_code)
                values (:issue, 'CLASSIFY', :status, cast(:output as jsonb),
                        (select id from ops.model_versions where role = 'GENERATION' and name = :model and approved
                          order by created_at desc limit 1),
                        :prompt, :request, cast(:references as jsonb), :error)
                """).param("issue", event.voice()).param("status", analysis.status())
                .param("output", analysis.outputJson()).param("model", analysis.model())
                .param("prompt", analysis.promptVersion()).param("request", event.id())
                .param("references", analysis.referencesJson()).param("error", analysis.errorCode()).update();
    }

    /** Only the state moves: the cleaned text a reader saw at this version is unchanged. */
    @Override
    public void analyzed(Event event, String state) {
        jdbc.sql("""
                update casework.issues set state = :state where id = :id and state = 'CLEANING'
                """).param("state", state).param("id", event.voice()).update();
    }

    @Override
    public void quarantine(Event event, String piiStatus) {
        jdbc.sql("""
                update casework.issues set pii_status = :status, state = 'QUARANTINED',
                    cleaning_config = 'voice-pattern-v1', row_version = row_version + 1
                 where id = :id
                """).param("status", piiStatus).param("id", event.voice()).update();
    }

    @Override
    public void finish(Event event, String status, String error) {
        jdbc.sql("""
                update ops.outbox set state = :status, last_error_code = :error, lease_owner = null,
                    lease_until = null, finished_at = now()
                 where event_id = :id
                """).param("id", event.id()).param("status", status).param("error", error).update();
    }

    @Override
    public void retryLater(Event event, String error) {
        jdbc.sql("""
                update ops.outbox set state = 'RETRY_WAIT', last_error_code = :error, lease_owner = null,
                    lease_until = null, available_at = now() + make_interval(secs => :delay)
                 where event_id = :id
                """).param("id", event.id()).param("error", error)
                .param("delay", Math.min(300, 15 << Math.min(event.attempts(), 4))).update();
    }
}
