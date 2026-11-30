// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.dao;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IssueIntakeJobDaoImpl implements IssueIntakeJobDao {
    private final JdbcClient jdbc;

    IssueIntakeJobDaoImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Event> lockNext() {
        return jdbc.sql("""
                select event_id, aggregate_id from ops.outbox
                 where aggregate_type = 'ISSUE' and event_type = 'VoiceIntakeRequested'
                   and state in ('PENDING', 'RETRY_WAIT') and available_at <= now()
                 order by available_at, created_at, event_id limit 1 for update skip locked
                """).query((rs, i) -> new Event(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class))).optional();
    }

    @Override
    public Optional<Input> lockInput(Event event) {
        return jdbc.sql("""
                select v.title, v.raw_blob_key, b.sha256, v.received_department_id, v.urgency_hint
                  from casework.issues v join intake.blobs b on b.blob_key = v.raw_blob_key
                 where v.id = :id and v.state in ('RECEIVED', 'CLEANING')
                   and b.state = 'ACTIVE' and b.zone = 'RAW_SENSITIVE'
                 for update of v
                """).param("id", event.voice()).query((rs, i) -> new Input(rs.getString(1), rs.getString(2),
                        rs.getBytes(3), rs.getObject(4, UUID.class), rs.getString(5))).optional();
    }

    @Override
    public void cleaned(Event event, String title, String body, String type, String urgency, UUID department) {
        jdbc.sql("""
                update casework.issues set clean_title = :title, clean_text = :body, pii_status = 'CLEANED',
                    cleaning_config = 'voice-pattern-v1', state = 'ANALYZED', row_version = row_version + 1
                 where id = :id
                """).param("title", title).param("body", body).param("id", event.voice()).update();
        jdbc.sql("""
                insert into casework.ai_analyses (issue_id, task, status, output_json, prompt_version, request_id)
                values (:voice, 'CLASSIFY', 'SUCCEEDED', jsonb_build_object('mode', 'DUMMY',
                        'type_suggested', cast(:type as text), 'urgency_suggested', cast(:urgency as text),
                        'primary_department_id', cast(:department as uuid)), 'voc-dummy-v1', :request)
                """).param("voice", event.voice()).param("type", type).param("urgency", urgency)
                .param("department", department).param("request", event.id()).update();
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
                update ops.outbox set state = :status, last_error_code = :error,
                    attempts = least(attempts + 1, max_attempts), finished_at = now()
                 where event_id = :id
                """).param("id", event.id()).param("status", status).param("error", error).update();
    }
}
