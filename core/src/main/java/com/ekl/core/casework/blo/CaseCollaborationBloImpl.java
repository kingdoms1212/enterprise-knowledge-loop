package com.ekl.core.casework.blo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.CommandResult;
import com.ekl.common.support.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.casework.CaseChange;
import com.ekl.core.casework.CaseCollaboration;
import com.ekl.core.casework.dao.CaseCollaborationDao;
import com.ekl.core.casework.dao.CaseCommandDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class CaseCollaborationBloImpl implements CaseCollaborationBlo {
    private static final Set<String> TASK_TYPES = Set.of("CONSULT", "WORK", "REVIEW");
    private static final Set<String> STANCES = Set.of("SUPPORT", "OPPOSE", "HOLD");
    private static final Set<String> REFERENCE_USES = Set.of("VIEWED", "REFERENCED", "APPLIED");
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final CaseCommandDao cases;
    private final CaseCollaborationDao tasks;

    CaseCollaborationBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                             CaseCommandDao cases, CaseCollaborationDao tasks) {
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.cases = cases;
        this.tasks = tasks;
    }

    @Override
    public CaseCollaboration.Tasks forCase(RequestActor actor, UUID caseId) {
        var session = login.current(actor);
        var row = tasks.recordContext(session.organizationId(), caseId).orElseThrow(this::notFound);
        var owner = row.department();
        requirePrimaryRead(session, caseId, owner);
        boolean canManage = mayManage(session, caseId, owner);
        boolean canRequest = canManage && !"CLOSED".equals(row.state()) && tasks.supportsCollaboration(caseId);
        return new CaseCollaboration.Tasks(tasks.forCase(session.organizationId(), caseId), canRequest, canManage,
                canRequest ? tasks.targetDepartments(session.organizationId(), owner) : List.of());
    }

    @Override
    public List<CaseCollaboration.Task> received(RequestActor actor) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "READ", null)) return List.of();
        return tasks.received(session).stream().filter(task -> targetAccess(session, task, "READ")).toList();
    }

    @Override
    public CommandResult request(RequestActor actor, UUID caseId, String key, CaseCollaboration.Request input) {
        var session = login.current(actor);
        commands.lockOrganization(session.organizationId());
        var row = cases.lock(session.organizationId(), caseId).orElseThrow(this::notFound);
        requirePrimaryRead(session, caseId, row.department());
        if (!mayManage(session, caseId, row.department())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var note = CommandRules.required(input.note(), 4000);
        var type = CommandRules.required(input.type(), 20);
        if (!TASK_TYPES.contains(type) || input.department() == null) throw invalid();
        boolean required = !Boolean.FALSE.equals(input.required());
        var hash = CommandRules.digest(input.department(), type, required, note, input.dueAt());
        return commands.once(session, "POST /cases/" + caseId + "/department-tasks", key, hash, 201, () -> {
            requireOpen(row);
            if (!tasks.supportsCollaboration(caseId)) throw conflict();
            boolean validDepartment = tasks.targetDepartments(session.organizationId(), row.department()).stream()
                    .anyMatch(department -> department.id().equals(input.department()));
            if (!validDepartment) throw invalid();
            var request = new CaseCollaboration.Request(input.department(), type, required, note, input.dueAt());
            var id = tasks.create(session, caseId, row.department(), request);
            tasks.addTransition(id, null, "REQUESTED", session.accountId(), null);
            return new CommandResult(id, null, 0L);
        });
    }

    @Override
    public CommandResult transition(RequestActor actor, UUID taskId, String command, CaseCollaboration.Transition input) {
        var session = login.current(actor);
        commands.lockOrganization(session.organizationId());
        var task = tasks.find(session.organizationId(), taskId).orElseThrow(this::notFound);
        var row = cases.lock(session.organizationId(), task.caseId()).orElseThrow(this::notFound);
        boolean fromPrimary = "cancel".equals(command) || "request".equals(command);
        if (fromPrimary) {
            requirePrimaryRead(session, task.caseId(), row.department());
            if (!mayManage(session, task.caseId(), row.department())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        } else {
            requireTargetWrite(session, task);
        }
        if (!"cancel".equals(command)) requireOpen(row);
        CommandRules.requireVersion(task.rowVersion(), input.version());
        var next = nextStatus(command, task.status());
        var reason = switch (next) {
            case "RETURNED", "CANCELLED" -> CommandRules.required(input.reason(), 2000);
            default -> input.reason() == null ? null : CommandRules.required(input.reason(), 2000);
        };
        var completion = "COMPLETED".equals(next) ? CommandRules.required(input.completion(), 4000) : null;
        var assignee = task.assignee();
        if ("ACCEPTED".equals(next)) {
            assignee = input.assignee() == null ? session.accountId() : input.assignee();
            if (!cases.handlerInDepartment(session.organizationId(), task.departmentId(), assignee)) throw invalid();
        } else if ("REQUESTED".equals(next)) {
            assignee = null;
        }
        tasks.change(task, next, assignee, completion);
        tasks.addTransition(taskId, task.status(), next, session.accountId(), reason);
        return new CommandResult(taskId, null, task.rowVersion() + 1);
    }

    @Override
    public CaseCollaboration.Records records(RequestActor actor, UUID taskId) {
        var session = login.current(actor);
        var task = tasks.find(session.organizationId(), taskId).orElseThrow(this::notFound);
        var context = tasks.recordContext(session.organizationId(), task.caseId()).orElseThrow(this::notFound);
        boolean ownCase = primaryRead(session, task.caseId(), context.department());
        if (!ownCase && !targetAccess(session, task, "READ")) throw notFound();
        var entries = new ArrayList<>(tasks.entries(taskId));
        for (var reference : tasks.references(taskId)) {
            var source = cases.readablePublishedSource(session.organizationId(),
                    new CaseChange.Reference(reference.document(), reference.knowledge(), null));
            if (source.isPresent() && mayRead(session, source.get().resource(), source.get().type())) {
                entries.add(new CaseCollaboration.Entry(reference.id(), "REFERENCE", reference.usage(),
                        (reference.document() == null ? reference.knowledge() : reference.document()).toString()));
            }
        }
        boolean canRespond = !"CLOSED".equals(context.state()) && !ownCase && targetAccess(session, task, "COMMENT");
        boolean writable = canRespond && isWorking(task.status());
        return new CaseCollaboration.Records(canRespond, writable, writable && context.decision() != null, entries);
    }

    @Override
    public UUID opinion(RequestActor actor, UUID taskId, CaseCollaboration.Opinion input) {
        var work = writableTask(actor, taskId);
        var stance = CommandRules.required(input.stance(), 20);
        if (!STANCES.contains(stance)) throw invalid();
        return tasks.addOpinion(work.task(), work.session().accountId(),
                new CaseCollaboration.Opinion(stance, CommandRules.required(input.body(), 4000)));
    }

    @Override
    public UUID action(RequestActor actor, UUID taskId, CaseCollaboration.Action input) {
        var work = writableTask(actor, taskId);
        if (work.row().decision() == null) throw conflict();
        return tasks.addAction(work.task(), work.session().accountId(), work.row().decision(),
                CommandRules.required(input.description(), 4000));
    }

    @Override
    public UUID reference(RequestActor actor, UUID taskId, CaseCollaboration.Reference input) {
        var work = writableTask(actor, taskId);
        var usage = CommandRules.required(input.usage(), 20);
        if (!REFERENCE_USES.contains(usage) || (input.document() == null) == (input.knowledge() == null)) throw invalid();
        var reason = "APPLIED".equals(usage) || input.reason() != null ? CommandRules.required(input.reason(), 2000) : null;
        var source = cases.publishedSource(work.session().organizationId(),
                new CaseChange.Reference(input.document(), input.knowledge(), reason)).orElseThrow(this::notFound);
        if (!mayRead(work.session(), source.resource(), source.type())) throw notFound();
        return tasks.addReference(work.task(), work.session().accountId(),
                new CaseCollaboration.Reference(input.document(), input.knowledge(), usage, reason), source.policyHash());
    }

    private Work writableTask(RequestActor actor, UUID taskId) {
        var session = login.current(actor);
        commands.lockOrganization(session.organizationId());
        var task = tasks.find(session.organizationId(), taskId).orElseThrow(this::notFound);
        var row = cases.lock(session.organizationId(), task.caseId()).orElseThrow(this::notFound);
        requireTargetWrite(session, task);
        requireOpen(row);
        if (!isWorking(task.status())) throw conflict();
        return new Work(session, task, row);
    }

    private void requireTargetWrite(SessionContext session, CaseCollaboration.Task task) {
        if (!targetAccess(session, task, "READ")) throw notFound();
        if (!targetAccess(session, task, "COMMENT")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private boolean targetAccess(SessionContext session, CaseCollaboration.Task task, String action) {
        return auth.allowsTaskAccess(session, task.caseId(), task.id(), action);
    }

    private boolean primaryRead(SessionContext session, UUID id, UUID department) {
        return auth.hasRole(session, "READ", department) && mayRead(session, id, "CASE");
    }

    private void requirePrimaryRead(SessionContext session, UUID id, UUID department) {
        if (!primaryRead(session, id, department)) throw notFound();
    }

    private boolean mayRead(SessionContext session, UUID id, String type) {
        var access = auth.checkRead(session, id, type);
        return access.allowed() && !access.emergency();
    }

    private boolean mayManage(SessionContext session, UUID id, UUID department) {
        return auth.hasRole(session, "DECIDE", department) && auth.check(session, id, "CASE", "DECIDE").allowed();
    }

    private String nextStatus(String command, String status) {
        return switch (command) {
            case "accept" -> from(status, "ACCEPTED", Set.of("REQUESTED"));
            case "start" -> from(status, "IN_PROGRESS", Set.of("ACCEPTED"));
            case "complete" -> from(status, "COMPLETED", Set.of("IN_PROGRESS"));
            case "return" -> from(status, "RETURNED", Set.of("REQUESTED", "ACCEPTED", "IN_PROGRESS"));
            case "cancel" -> from(status, "CANCELLED", Set.of("REQUESTED", "ACCEPTED", "IN_PROGRESS", "RETURNED"));
            case "request" -> from(status, "REQUESTED", Set.of("RETURNED"));
            default -> throw notFound();
        };
    }

    private String from(String status, String target, Set<String> allowed) {
        if (!allowed.contains(status)) throw conflict();
        return target;
    }

    private boolean isWorking(String status) {
        return "ACCEPTED".equals(status) || "IN_PROGRESS".equals(status);
    }

    private void requireOpen(CaseCommandDao.LockedCase row) {
        if ("CLOSED".equals(row.state())) throw conflict();
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    private record Work(SessionContext session, CaseCollaboration.Task task, CaseCommandDao.LockedCase row) {}
}
