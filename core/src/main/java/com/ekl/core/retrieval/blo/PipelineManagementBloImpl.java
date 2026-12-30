// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S075] 2026-12-28 분류 방식을 키워드 규칙으로 되돌리기(관문 없이, 사유·감사 기록)
package com.ekl.core.retrieval.blo;

import java.util.Objects;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.retrieval.PipelineManagement;
import com.ekl.core.retrieval.dao.EvaluationDao;
import com.ekl.core.retrieval.dao.PipelineManagementDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class PipelineManagementBloImpl implements PipelineManagementBlo {
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final PipelineManagementDao dao;
    private final EvaluationDao evaluation;

    PipelineManagementBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                              PipelineManagementDao dao, EvaluationDao evaluation) {
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.evaluation = evaluation;
    }

    @Override
    public PipelineManagement.Overview overview(RequestActor actor) {
        var session = manager(actor);
        var org = session.organizationId();
        return new PipelineManagement.Overview(dao.active(org).orElse(null), dao.versions(), dao.runs(org), dao.history(org),
                evaluation.coverage(org), evaluation.sets(org), evaluation.feedbackCandidates(org),
                dao.activeTriagePrompt(org).orElse(null), dao.triageHistory(org),
                dao.triageDepartments(org));
    }

    @Override
    public CommandResult change(RequestActor actor, UUID version, String key, boolean rollback, PipelineManagement.Switch input) {
        var session = manager(actor);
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
            dao.adoptPipelineIndex(org, version);
            dao.enqueueReindex(session);
            return new CommandResult(transition, null, null);
        });
    }

    @Override
    public CommandResult prepare(RequestActor actor, UUID version, String key) {
        var session = manager(actor);
        var org = session.organizationId();
        commands.lockOrganization(org);
        return commands.once(session, "POST /pipelines/" + version + "/candidate-index", key,
                CommandRules.digest(version), 202, () -> {
                    if (version.equals(dao.active(org).orElse(null)) || dao.versions().stream().noneMatch(v -> v.id().equals(version)
                            && "PGVECTOR_FTS".equals(v.backend()))) throw conflict();
                    dao.enqueueCandidateIndex(session, version);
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
    public CommandResult changeTriage(RequestActor actor, String prompt, String key, boolean rollback,
                                      PipelineManagement.TriageSwitch input) {
        var session = manager(actor);
        var org = session.organizationId();
        if (input == null || prompt == null || !prompt.matches("[a-z0-9][a-z0-9.-]{0,99}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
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
                    return new CommandResult(dao.switchTriage(session, prompt, previous, input.run(), reason), null, null);
                });
    }

    /**
     * [S075] Back to the keyword rule at any time, with no gate: it is the more conservative method (no model, every
     * suggestion a person confirms anyway). It goes into the same history as activations and rollbacks, so a rollback
     * can later return to a prompt that was active before, and an audit event names who did it and why.
     */
    @Override
    public CommandResult useTriageRules(RequestActor actor, String key, PipelineManagement.RulesSwitch input) {
        var session = manager(actor);
        var org = session.organizationId();
        if (input == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        commands.lockOrganization(org);
        var reason = CommandRules.required(input.reason(), 2000);
        var hash = CommandRules.digest(reason, input.expectedActive());
        return commands.once(session, "POST /triage-rules/activate", key, hash, 200, () -> {
            var previous = dao.activeTriagePrompt(org).orElse(null);
            // Already on the rule, or somebody switched since the caller looked.
            if (previous == null || !previous.equals(input.expectedActive())) throw conflict();
            return new CommandResult(dao.switchTriage(session, null, previous, null, reason), null, null);
        });
    }

    /**
     * What a department does, sent with it as a triage candidate (S072). Only the organization's own active
     * departments; an empty duty clears it so the prompt sees the name only. The next intake job uses it.
     */
    @Override
    public CommandResult setDuty(RequestActor actor, UUID department, String key, PipelineManagement.DutyChange input) {
        var session = manager(actor);
        var org = session.organizationId();
        if (input == null || department == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var duty = input.duty() == null || input.duty().isBlank() ? null : input.duty().strip();
        if (duty != null && duty.length() > 300) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        var reason = CommandRules.required(input.reason(), 2000);
        commands.lockOrganization(org);
        return commands.once(session, "PUT /triage-departments/" + department + "/duty", key,
                CommandRules.digest(duty, reason), 200, () -> {
                    if (!dao.setDuty(org, department, duty)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
                    return new CommandResult(department, null, null);
                });
    }

    private SessionContext manager(RequestActor actor) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "MANAGE_PIPELINE", null)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return session;
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }
}
