// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S075] 2026-12-28 분류 방식을 키워드 규칙으로 되돌리기(관문 없이, 사유·감사 기록)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.retrieval.blo;

import java.util.Objects;
import java.util.UUID;

import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.common.support.dao.OutboxDao;
import com.ekl.common.organization.dao.DirectoryDao;
import com.ekl.common.document.dao.DocumentDao;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.BadRequestException;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.retrieval.PipelineManagement;
import com.ekl.core.retrieval.dao.EvaluationQueryDao;
import com.ekl.core.retrieval.dao.PipelineManagementDao;
import org.springframework.stereotype.Component;

@Component
class PipelineManagementBloImpl implements PipelineManagementBlo {
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final PipelineManagementDao dao;
    private final EvaluationQueryDao evaluation;
    private final OutboxDao jobs;
    private final DocumentDao documents;
    private final KnowledgeDao knowledge;
    private final DirectoryDao directory;
    private final AuditDao audit;

    PipelineManagementBloImpl(AuthorizationBlo auth, CommandBlo commands,
                              PipelineManagementDao dao, EvaluationQueryDao evaluation, OutboxDao jobs, DocumentDao documents,
                              KnowledgeDao knowledge, DirectoryDao directory, AuditDao audit) {
        this.jobs = jobs;
        this.documents = documents;
        this.knowledge = knowledge;
        this.directory = directory;
        this.audit = audit;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.evaluation = evaluation;
    }

    @Override
    public PipelineManagement.Overview overview(SessionContext session) {
        manager(session);
        var org = session.organizationId();
        return new PipelineManagement.Overview(dao.active(org).orElse(null), dao.versions(), dao.runs(org), dao.history(org),
                evaluation.coverage(org), evaluation.sets(org), evaluation.feedbackCandidates(org),
                dao.activeTriagePrompt(org).orElse(null), dao.triageHistory(org),
                dao.triageDepartments(org));
    }

    @Override
    public CommandResult change(SessionContext session, UUID version, String key, boolean rollback, PipelineManagement.Switch input) {
        manager(session);
        var org = session.organizationId();
        commands.lockOrganization(org);
        var reason = CommandRules.required(input.reason(), 2000);
        var hash = CommandRules.digest(input.run(), reason, input.expectedActive());
        return commands.once(session, "POST /pipelines/" + version + (rollback ? "/rollback" : "/activate"), key, hash, 200, () -> {
            var previous = dao.active(org).orElse(null);
            if (!Objects.equals(previous, input.expectedActive()) || version.equals(previous)) throw conflict();
            if (rollback ? input.run() != null || !dao.wasActivated(org, version)
                    : input.run() == null || !dao.hasGate(org, version, input.run())) throw conflict();
            var transition = dao.switchTo(session, version, previous, input.run(), reason);
            // An index the new pipeline already built (and was evaluated on) becomes active at once; only content
            // it does not cover yet, or that changed since, is reindexed.
            documents.adoptPipelineIndex(org, version);
            knowledge.adoptPipelineIndex(org, version);
            jobs.enqueuePipelineReindex(session);
            return new CommandResult(transition, null, null);
        });
    }

    @Override
    public CommandResult prepare(SessionContext session, UUID version, String key) {
        manager(session);
        var org = session.organizationId();
        commands.lockOrganization(org);
        return commands.once(session, "POST /pipelines/" + version + "/candidate-index", key,
                CommandRules.digest(version), 202, () -> {
                    if (version.equals(dao.active(org).orElse(null)) || dao.versions().stream().noneMatch(v -> v.id().equals(version)
                            && "PGVECTOR_FTS".equals(v.backend()))) throw conflict();
                    jobs.enqueueCandidateIndex(session, version);
                    return new CommandResult(version, null, null);
                });
    }

    /**
     * The triage prompt follows the same gate as a pipeline version (R51): activating needs a PASS run of that very
     * prompt on a HOLDOUT CLASSIFY set (the composite foreign key checks the run, prompt and verdict again), and a
     * rollback may only return to a prompt that was activated before. The next intake job uses the new prompt; earlier
     * suggestions stay as they were.
     */
    @Override
    public CommandResult changeTriage(SessionContext session, String prompt, String key, boolean rollback,
                                      PipelineManagement.TriageSwitch input) {
        manager(session);
        var org = session.organizationId();
        if (input == null || prompt == null || !prompt.matches("[a-z0-9][a-z0-9.-]{0,99}")) {
            throw new BadRequestException();
        }
        commands.lockOrganization(org);
        var reason = CommandRules.required(input.reason(), 2000);
        var hash = CommandRules.digest(input.run(), reason, input.expectedActive());
        return commands.once(session, "POST /triage-prompts/" + prompt + (rollback ? "/rollback" : "/activate"), key, hash,
                200, () -> {
                    var previous = dao.activeTriagePrompt(org).orElse(null);
                    if (!Objects.equals(previous, input.expectedActive()) || prompt.equals(previous)) throw conflict();
                    if (rollback ? input.run() != null || !dao.wasTriageActivated(org, prompt)
                            : input.run() == null || !dao.hasTriageGate(org, prompt, input.run())) throw conflict();
                    return new CommandResult(switchTriage(session, prompt, previous, input.run(), reason), null, null);
                });
    }

    /**
     * [S075] Back to the keyword rule at any time, with no gate: it is the more conservative method (no model, every
     * suggestion a person confirms anyway). It goes into the same history as activations and rollbacks, so a rollback
     * can later return to a prompt that was active before, and an audit event names who did it and why.
     */
    @Override
    public CommandResult useTriageRules(SessionContext session, String key, PipelineManagement.RulesSwitch input) {
        manager(session);
        var org = session.organizationId();
        if (input == null) throw new BadRequestException();
        commands.lockOrganization(org);
        var reason = CommandRules.required(input.reason(), 2000);
        var hash = CommandRules.digest(reason, input.expectedActive());
        return commands.once(session, "POST /triage-rules/activate", key, hash, 200, () -> {
            var previous = dao.activeTriagePrompt(org).orElse(null);
            // Already on the rule, or somebody switched since the caller looked.
            if (previous == null || !previous.equals(input.expectedActive())) throw conflict();
            return new CommandResult(switchTriage(session, null, previous, null, reason), null, null);
        });
    }

    /**
     * What a department does, sent with it as a triage candidate (S072). Only the organization's own active
     * departments; an empty duty clears it so the prompt sees the name only. The next intake job uses it.
     */
    @Override
    public CommandResult setDuty(SessionContext session, UUID department, String key, PipelineManagement.DutyChange input) {
        manager(session);
        var org = session.organizationId();
        if (input == null || department == null) throw new BadRequestException();
        var duty = input.duty() == null || input.duty().isBlank() ? null : input.duty().strip();
        if (duty != null && duty.length() > 300) throw new UnprocessableException();
        var reason = CommandRules.required(input.reason(), 2000);
        commands.lockOrganization(org);
        return commands.once(session, "PUT /triage-departments/" + department + "/duty", key,
                CommandRules.digest(duty, reason), 200, () -> {
                    if (!directory.setDuty(org, department, duty)) throw new NotFoundException();
                    return new CommandResult(department, null, null);
                });
    }

    private SessionContext manager(SessionContext session) {
        if (!auth.hasRole(session, "MANAGE_PIPELINE", null)) throw new ForbiddenException();
        return session;
    }

    private BusinessException conflict() {
        return new ConflictException();
    }

    /** [S075] Every change of the triage method is also an audit event (who, from what to what, why). */
    private UUID switchTriage(SessionContext session, String prompt, String previous, UUID run, String reason) {
        var kind = prompt == null ? "RULES" : run == null ? "ROLLBACK" : "ACTIVATE";
        var id = dao.switchTriage(session, prompt, previous, run, reason);
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), "TRIAGE_METHOD_CHANGE",
                "TRIAGE_PROMPT_ACTIVATION", id).reason(kind).after("prompt", prompt, "previous", previous,
                "gate_eval_run_id", run, "reason", reason));
        return id;
    }
}
