// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S008] 2026-11-29 합의 부서 열람자가 없는 지식 상신 차단
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S016] 2026-11-29 승인 대상에 실제 배포 대상 해시 포함
// [S018] 2026-11-29 지식 상신 회수
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S032] 2026-11-30 권한 선언 자동 시험과 리뷰 P3 결함 수정
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
package com.ekl.core.knowledge.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandRules;
import com.ekl.core.knowledge.KnowledgeReview.Pending;
import com.ekl.core.knowledge.KnowledgeReview.Version;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class KnowledgeReviewDaoImpl extends BaseDao<KnowledgeVersionSummary> implements KnowledgeReviewDao {
    private static final String STEP = """
            select s.id, l.id, v.knowledge_id, l.version_id, s.department_id, l.drafter_id, s.state, s.row_version,
                   case when s.state in ('RETURNED', 'REJECTED') then d.reason end, s.step_kind
            from knowledge.approval_line_steps s join knowledge.approval_lines l on l.id = s.line_id
            join knowledge.knowledge_versions v on v.id = l.version_id
            left join knowledge.approval_step_decisions d on d.step_id = s.id
            where l.organization_id = :org and s.step_kind in ('AGREE','FINAL')
            """;

    private final JdbcClient jdbc;

    KnowledgeReviewDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.knowledge_versions", KnowledgeVersionSummary.class).secured());
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Version> lockVersion(UUID organization, UUID knowledge, UUID version) {
        return jdbc.sql("""
                select v.id, v.created_by, p.owner_department_id, v.state, v.row_version, v.content_hash,
                       a.canonical_hash, p.effective_policy_hash, v.current_submission_id
                from knowledge.knowledge_versions v join knowledge.knowledge k on k.id = v.knowledge_id
                join iam.resource_policies p on p.resource_id = v.id and p.organization_id = k.organization_id
                join iam.acls a on a.id = p.acl_id
                where v.id = :version and k.id = :knowledge and k.organization_id = :org and not p.blocked
                for update of v, p
                """).param("org", organization).param("knowledge", knowledge).param("version", version)
                .query((r, ix) -> new Version(r.getObject(1, UUID.class), r.getObject(2, UUID.class),
                        r.getObject(3, UUID.class), r.getString(4), r.getLong(5), r.getBytes(6),
                        r.getBytes(7), r.getBytes(8), r.getObject(9, UUID.class))).optional();
    }

    @Override
    public Optional<Pending> step(UUID organization, UUID step) {
        return selectStep(" and s.id = :id for update of s, l", organization, step);
    }

    @Override
    public Optional<Pending> stepForVersion(UUID organization, UUID version, UUID assignment) {
        return jdbc.sql(STEP + """
                 and l.version_id = :id order by l.line_no desc,
                   (s.state = 'OPEN' and s.department_id = (select department_id from iam.assignments
                     where id = :assignment and organization_id = :org)) desc, s.step_order desc limit 1
                """).param("org", organization).param("id", version).param("assignment", assignment)
                .query(this::pending).optional();
    }

    private Optional<Pending> selectStep(String predicate, UUID organization, UUID id) {
        return jdbc.sql(STEP + predicate).param("org", organization).param("id", id)
                .query(this::pending).optional();
    }

    private Pending pending(java.sql.ResultSet r, int ix) throws java.sql.SQLException {
        return new Pending(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getObject(3, UUID.class),
                r.getObject(4, UUID.class), r.getObject(5, UUID.class), r.getObject(6, UUID.class),
                r.getString(7), r.getLong(8), r.getString(9), r.getString(10));
    }

    @Override
    public boolean decidedByPerson(UUID line, UUID actor) {
        return jdbc.sql("""
                select exists(select 1 from knowledge.approval_step_decisions d
                    join iam.users u on u.id = d.decided_by join iam.users a on a.person_id = u.person_id
                    where d.line_id = :line and a.id = :actor and a.organization_id = u.organization_id)
                """).param("line", line).param("actor", actor).query(Boolean.class).single();
    }

    @Override
    public byte[] caseSourceHash(UUID version) {
        var hashes = jdbc.sql("""
                select c.id, c.current_decision_id, o.id, o.result, o.summary, o.applicability,
                       o.limitations, p.policy_revision, p.effective_policy_hash
                  from knowledge.knowledge_sources s join casework.issues c on c.id = s.issue_id
                  join casework.outcomes o on o.id = s.outcome_id and o.issue_id = c.id
                  join iam.resource_policies p on p.resource_id = c.id
                 where s.version_id = :version and c.state = 'CLOSED' and not p.blocked
                   and (o.state = 'VERIFIED' or (o.state = 'DRAFT' and c.current_decision_id = o.decision_id
                       and exists (select 1 from knowledge.issue_draft_origins a
                                   where a.issue_id = c.id and a.version_id = s.version_id)))
                 order by s.id for share of c, o, p
                """).param("version", version).query((r, i) -> CommandRules.digest(r.getObject(1), r.getObject(2),
                r.getObject(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7),
                r.getLong(8), r.getBytes(9))).list();
        return CommandRules.digest(hashes.toArray());
    }

    @Override
    public boolean earlierStepsDone(UUID line) {
        return jdbc.sql("""
                select not exists(select 1 from knowledge.approval_line_steps
                    where line_id = :line and step_order = 1 and state not in ('APPROVED','EXCLUDED'))
                """).param("line", line).query(Boolean.class).single();
    }

    @Override
    public void agree(Pending step, UUID actor, String reason) {
        jdbc.sql("""
                insert into knowledge.approval_step_decisions (step_id, line_id, decision, reason, decided_by)
                values (:step, :line, 'APPROVE', :reason, :actor)
                """).param("step", step.id()).param("line", step.line()).param("reason", reason).param("actor", actor).update();
        jdbc.sql("""
                update knowledge.approval_line_steps set state = 'APPROVED', decided_by = :actor,
                    decided_at = now(), row_version = row_version + 1 where id = :step
                """).param("step", step.id()).param("actor", actor).update();
        if (earlierStepsDone(step.line())) {
            jdbc.sql("""
                    update knowledge.approval_line_steps set state = 'OPEN', row_version = row_version + 1
                     where line_id = :line and step_kind = 'FINAL' and state = 'PENDING'
                    """).param("line", step.line()).update();
        }
    }

    @Override
    public void verifyOutcome(UUID version, UUID actor) {
        jdbc.sql("""
                update casework.outcomes o set state = 'VERIFIED', verified_by = :actor, verified_at = now(),
                    evidence_revision_hash = s.source_revisions_hash, row_version = o.row_version + 1
                from knowledge.issue_draft_origins a
                join knowledge.knowledge_sources source on source.version_id = a.version_id and source.issue_id = a.issue_id
                join knowledge.knowledge_versions v on v.id = a.version_id
                join knowledge.submissions s on s.id = v.current_submission_id
                where a.version_id = :version and o.id = source.outcome_id and o.state = 'DRAFT'
                """).param("version", version).param("actor", actor).update();
    }

    @Override
    public boolean samePerson(UUID first, UUID second) {
        return jdbc.sql("""
                select exists (
                  select 1 from iam.users a join iam.users b on b.person_id = a.person_id
                  where a.id = :actor and b.id = :author
                )
                """).param("actor", first).param("author", second).query(Boolean.class).single();
    }

    @Override
    public byte[] documentSourceHash(UUID version) {
        var hashes = jdbc.sql("""
                select s.document_version_id, s.source_role, s.source_locator::text, v.sha256,
                       p.effective_policy_hash, p.policy_revision
                from knowledge.knowledge_sources s
                join intake.document_versions v on v.id = s.document_version_id
                join intake.documents d on d.id = v.document_id and d.published_version_id = v.id
                join iam.resource_policies p on p.resource_id = d.id
                where s.version_id = :version and v.publish_state = 'PUBLISHED' and d.disposed_at is null
                  and not p.blocked
                order by s.id for share of v, d, p
                """).param("version", version).query((r, ix) -> CommandRules.digest(
                r.getObject(1, UUID.class), r.getString(2), r.getString(3),
                r.getBytes(4), r.getBytes(5), r.getLong(6))).list();
        return CommandRules.digest(hashes.toArray());
    }

    @Override
    public UUID submit(UUID organization, Version version, UUID author, byte[] sources, byte[] targets,
                       List<com.ekl.core.knowledge.KnowledgeReview.Adjustment> adds,
                       List<com.ekl.core.knowledge.KnowledgeReview.Adjustment> excludes) {
        var submission = jdbc.sql("""
                insert into knowledge.submissions (version_id, submission_no, submitted_by, content_hash, acl_hash,
                    effective_policy_hash, source_revisions_hash, distribution_targets_hash)
                select :id, coalesce(max(submission_no), 0) + 1, :author, :content, :acl, :policy, :sources, :targets
                from knowledge.submissions where version_id = :id returning id
                """).param("id", version.id()).param("author", author).param("content", version.contentHash())
                .param("acl", version.aclHash()).param("policy", version.policyHash()).param("sources", sources)
                .param("targets", targets).query(UUID.class).single();
        jdbc.sql("""
                update knowledge.knowledge_versions set state = 'REVIEW', current_submission_id = :submission,
                    submitted_by = :author, submitted_at = now(), row_version = row_version + 1
                where id = :id
                """).param("submission", submission).param("author", author).param("id", version.id()).update();
        var line = jdbc.sql("""
                insert into knowledge.approval_lines (organization_id, version_id, line_no, drafter_id,
                    submission_id, state, submitted_at, issue_id)
                select :org, :version, coalesce(max(line_no), 0) + 1, :author, :submission, 'IN_PROGRESS', now(),
                    (select issue_id from knowledge.issue_draft_origins where version_id = :version)
                from knowledge.approval_lines where version_id = :version returning id
                """).param("org", organization).param("version", version.id()).param("author", author)
                .param("submission", submission).query(UUID.class).single();
        int agreements = jdbc.sql("""
                insert into knowledge.approval_line_steps (organization_id, line_id, step_order,
                    step_kind, department_id, state, task_id)
                select distinct on (t.department_id) :org, :line, 1, 'AGREE', t.department_id, 'OPEN', t.id
                  from knowledge.issue_draft_origins a join casework.issue_department_tasks t on t.issue_id = a.issue_id
                  join iam.departments d on d.id = t.department_id and d.organization_id = t.organization_id
                 where a.version_id = :version and t.status = 'COMPLETED' and d.active
                 order by t.department_id, t.id
                """).param("org", organization).param("line", line).param("version", version.id()).update();
        for (var exclude : excludes) {
            var excluded = jdbc.sql("""
                    update knowledge.approval_line_steps set state = 'EXCLUDED', excluded_reason = :reason,
                        excluded_by = :author, excluded_at = now()
                     where line_id = :line and step_kind = 'AGREE' and origin = 'AUTO' and department_id = :department
                    """).param("reason", exclude.reason()).param("author", author).param("line", line)
                    .param("department", exclude.department()).update();
            if (excluded == 0) throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT);
            agreements -= excluded;
        }
        for (var add : adds) {
            agreements += jdbc.sql("""
                    insert into knowledge.approval_line_steps (organization_id, line_id, step_order, step_kind,
                        department_id, state, origin, added_reason)
                    select :org, :line, 1, 'AGREE', d.id, 'OPEN', 'ADDED', :reason from iam.departments d
                     where d.id = :department and d.organization_id = :org and d.active
                    on conflict (line_id, step_kind, department_id) do nothing
                    """).param("org", organization).param("line", line).param("department", add.department())
                    .param("reason", add.reason()).update();
        }
        return jdbc.sql("""
                insert into knowledge.approval_line_steps (organization_id, line_id, step_order,
                    step_kind, department_id, state) values (:org, :line, 2, 'FINAL', :department, :state) returning id
                """).param("org", organization).param("line", line).param("department", version.department())
                .param("state", agreements == 0 ? "OPEN" : "PENDING")
                .query(UUID.class).single();
    }

    @Override
    public List<com.ekl.core.knowledge.KnowledgeReview.LineDepartment> automaticAgreements(UUID version) {
        return jdbc.sql("""
                select distinct d.id, d.name
                  from knowledge.issue_draft_origins a join casework.issue_department_tasks t on t.issue_id = a.issue_id
                  join iam.departments d on d.id = t.department_id and d.organization_id = t.organization_id
                 where a.version_id = :version and t.status = 'COMPLETED' and d.active
                 order by d.name, d.id
                """).param("version", version).query((rs, i) -> new com.ekl.core.knowledge.KnowledgeReview.LineDepartment(
                        rs.getObject(1, UUID.class), rs.getString(2))).list();
    }

    @Override
    public List<com.ekl.core.knowledge.KnowledgeReview.LineDepartment> activeDepartments(UUID organization) {
        return jdbc.sql("""
                select d.id, d.name from iam.departments d
                 where d.organization_id = :org and d.active and d.valid_from <= now()
                   and (d.valid_to is null or d.valid_to > now())
                 order by d.name, d.id
                """).param("org", organization).query((rs, i) -> new com.ekl.core.knowledge.KnowledgeReview.LineDepartment(
                        rs.getObject(1, UUID.class), rs.getString(2))).list();
    }

    @Override
    public boolean matchesSubmission(Version version, byte[] sources, byte[] targets) {
        return jdbc.sql("""
                select exists (select 1 from knowledge.submissions
                 where id = :id and content_hash = :content and acl_hash = :acl and effective_policy_hash = :policy
                 and source_revisions_hash = :sources and distribution_targets_hash = :targets)
                """).param("id", version.submission()).param("content", version.contentHash())
                .param("acl", version.aclHash()).param("policy", version.policyHash())
                .param("sources", sources).param("targets", targets).query(Boolean.class).single();
    }

    @Override
    public void recordDecision(Version version, Pending step, UUID actor, String decision, String reason) {
        var review = jdbc.sql("""
                insert into knowledge.reviews (version_id, submission_id, reviewer_id, decision, reason,
                    content_hash, acl_hash, effective_policy_hash, source_revisions_hash, distribution_targets_hash)
                select version_id, id, :actor, :decision, :reason, content_hash, acl_hash, effective_policy_hash,
                       source_revisions_hash, distribution_targets_hash from knowledge.submissions where id = :submission
                returning id
                """).param("actor", actor).param("decision", decision).param("reason", reason)
                .param("submission", version.submission()).query(UUID.class).single();
        var closed = switch (decision) {
            case "APPROVE" -> "APPROVED";
            case "RETURN" -> "RETURNED";
            default -> "REJECTED";
        };
        jdbc.sql("""
                insert into knowledge.approval_step_decisions (step_id, line_id, decision, reason, decided_by, review_id)
                values (:step, :line, :decision, :reason, :actor, :review)
                """).param("step", step.id()).param("line", step.line()).param("decision", decision)
                .param("reason", reason).param("actor", actor).param("review", review).update();
        jdbc.sql("""
                update knowledge.approval_line_steps set state = :closed, decided_by = :actor,
                    decided_at = now(), row_version = row_version + 1 where id = :step
                """).param("closed", closed).param("actor", actor).param("step", step.id()).update();
        jdbc.sql("""
                update knowledge.approval_lines set state = :closed, closed_at = now(), row_version = row_version + 1
                where id = :line
                """).param("closed", closed).param("line", step.line()).update();
        jdbc.sql("""
                update knowledge.approval_line_steps set state = 'CANCELLED', row_version = row_version + 1
                where line_id = :line and state in ('OPEN','PENDING')
                """).param("line", step.line()).update();
        jdbc.sql("APPROVE".equals(decision) ? """
                update knowledge.knowledge_versions set state = 'PUBLISHED', published_at = now(),
                    review_due_at = case when expires_at is null or expires_at > now() + make_interval(days => 180)
                                         then now() + make_interval(days => 180) else expires_at end,
                    row_version = row_version + 1 where id = :id
                """ : """
                update knowledge.knowledge_versions set state = 'DRAFT', current_submission_id = null,
                    submitted_by = null, submitted_at = null, row_version = row_version + 1 where id = :id
                """).param("id", version.id()).update();
    }

    @Override
    public void rejectIssueKnowledge(UUID organization, UUID version, UUID actor) {
        var issues = jdbc.sql("""
                update casework.issues c set knowledge_requested = false, knowledge_requested_by = null,
                    knowledge_requested_at = null, row_version = c.row_version + 1
                  from knowledge.issue_draft_origins o
                 where o.version_id = :version and c.id = o.issue_id and c.knowledge_requested
                returning c.id
                """).param("version", version).query(UUID.class).list();
        for (var issue : issues) {
            jdbc.sql("""
                    insert into audit.audit_events (organization_id, actor_id, action, target_type, target_resource_id,
                        decision, reason_code, after_meta)
                    values (:org, :actor, 'ISSUE_KNOWLEDGE_REJECTED', 'ISSUE', :issue, 'ALLOW', 'KNOWLEDGE_REJECTED',
                        jsonb_build_object('version_id', cast(:version as text)))
                    """).param("org", organization).param("actor", actor).param("issue", issue)
                    .param("version", version).update();
        }
    }

    @Override
    public boolean issueKnowledgeOff(UUID version) {
        return jdbc.sql("""
                select exists (select 1 from knowledge.issue_draft_origins o join casework.issues c on c.id = o.issue_id
                                where o.version_id = :version and not c.knowledge_requested)
                """).param("version", version).query(Boolean.class).single();
    }

    @Override
    public List<UUID> agreementDepartments(UUID finalStep) {
        return jdbc.sql("""
                select s.department_id from knowledge.approval_line_steps f
                  join knowledge.approval_line_steps s on s.line_id = f.line_id and s.step_kind = 'AGREE'
                 where f.id = :step and s.state <> 'EXCLUDED' order by s.department_id
                """).param("step", finalStep).query(UUID.class).list();
    }

    @Override
    public List<SessionContext> approvers(UUID organization, UUID department, UUID drafter) {
        return jdbc.sql("""
                select distinct u.id, e.id, e.employee_no, u.display_name, a.id
                  from iam.assignments a
                  join iam.employments e on e.id = a.employment_id and e.organization_id = a.organization_id
                  join iam.users u on u.person_id = e.person_id and u.organization_id = e.organization_id
                  join iam.role_bindings rb on rb.assignment_id = a.id and rb.status = 'ACTIVE'
                   and rb.valid_from <= statement_timestamp() and (rb.valid_to is null or rb.valid_to > statement_timestamp())
                  join iam.role_permissions rp on rp.role_id = rb.role_id and rp.permission_code = 'APPROVE'
                 where a.organization_id = :org and a.department_id = :dept and a.status = 'ACTIVE'
                   and a.valid_from <= statement_timestamp() and (a.valid_to is null or a.valid_to > statement_timestamp())
                   and e.status = 'ACTIVE' and e.valid_from <= statement_timestamp()
                   and (e.valid_to is null or e.valid_to > statement_timestamp())
                   and u.active and u.deactivated_at is null
                   and not exists (select 1 from iam.users d where d.id = :drafter and d.person_id = u.person_id)
                 order by u.id, a.id limit 50
                """).param("org", organization).param("dept", department).param("drafter", drafter)
                .query((row, index) -> new SessionContext(organization, row.getObject(1, UUID.class),
                        row.getObject(2, UUID.class), row.getString(3), row.getString(4), row.getObject(5, UUID.class), 0))
                .list();
    }

    @Override
    public boolean hasPlaceholder(UUID version, String marker) {
        return jdbc.sql("select strpos(body, :marker) > 0 from knowledge.knowledge_versions where id = :id")
                .param("marker", marker).param("id", version).query(Boolean.class).single();
    }

    @Override
    public byte[] plannedTargetsHash(UUID version) {
        var rows = jdbc.sql("""
                select d.trigger, d.audience_policy, d.acknowledgement_required, t.department_id, t.active,
                       t.excluded, t.include_descendants
                  from distribution.distributions d
                  join distribution.distribution_targets t on t.distribution_id = d.id
                 where d.version_id = :version and d.state = 'PLANNED'
                 order by d.trigger, t.department_id, t.include_descendants, t.excluded
                """).param("version", version).query((r, i) -> CommandRules.digest(r.getString(1), r.getString(2),
                        r.getBoolean(3), r.getObject(4, UUID.class), r.getBoolean(5), r.getBoolean(6), r.getBoolean(7)))
                .list();
        return CommandRules.digest(rows.toArray());
    }

    @Override
    public Optional<UUID> openLine(UUID version) {
        return jdbc.sql("""
                select l.id from knowledge.approval_lines l
                 where l.version_id = :version and l.state = 'IN_PROGRESS'
                   and not exists (select 1 from knowledge.approval_line_steps s
                                    where s.line_id = l.id and s.step_kind = 'FINAL' and s.state <> 'OPEN'
                                      and s.state <> 'PENDING')
                 order by l.line_no desc limit 1 for update
                """).param("version", version).query(UUID.class).optional();
    }

    @Override
    public void withdraw(Version version, UUID line, UUID actor, String reason) {
        jdbc.sql("""
                update knowledge.approval_line_steps set state = 'CANCELLED', row_version = row_version + 1
                 where line_id = :line and state in ('OPEN', 'PENDING')
                """).param("line", line).update();
        jdbc.sql("""
                update knowledge.approval_lines set state = 'WITHDRAWN', closed_at = now(), row_version = row_version + 1
                 where id = :line
                """).param("line", line).update();
        jdbc.sql("""
                update knowledge.knowledge_versions set state = 'DRAFT', current_submission_id = null,
                    submitted_by = null, submitted_at = null, row_version = row_version + 1 where id = :id
                """).param("id", version.id()).update();
        jdbc.sql("""
                insert into audit.audit_events (organization_id, actor_id, action, target_type, target_resource_id,
                    decision, reason_code, after_meta)
                select k.organization_id, :actor, 'KNOWLEDGE_WITHDRAW', 'KNOWLEDGE_VERSION', v.id, 'ALLOW', 'WITHDRAWN',
                       jsonb_build_object('reason', cast(:reason as text))
                  from knowledge.knowledge_versions v join knowledge.knowledge k on k.id = v.knowledge_id where v.id = :id
                """).param("actor", actor).param("id", version.id()).param("reason", reason).update();
    }
}
