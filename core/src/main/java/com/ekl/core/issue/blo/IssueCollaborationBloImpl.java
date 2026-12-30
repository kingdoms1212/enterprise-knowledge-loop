// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.issue.blo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.dao.IssueCollaborationDao;
import com.ekl.core.issue.dao.IssueCommandDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class IssueCollaborationBloImpl implements IssueCollaborationBlo {
    private static final Set<String> TASK_TYPES = Set.of("CONSULT", "WORK", "REVIEW");
    private static final Set<String> STANCES = Set.of("SUPPORT", "OPPOSE", "HOLD");
    private static final Set<String> REFERENCE_USES = Set.of("VIEWED", "REFERENCED", "APPLIED");
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final IssueCommandDao cases;
    private final IssueCollaborationDao tasks;

    IssueCollaborationBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                             IssueCommandDao cases, IssueCollaborationDao tasks) {
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.cases = cases;
        this.tasks = tasks;
    }

    @Override
    public IssueCollaboration.Tasks forIssue(RequestActor actor, UUID issueId) {
        var session = login.current(actor);
        var row = tasks.recordContext(session.organizationId(), issueId).orElseThrow(this::notFound);
        var owner = row.department();
        requirePrimaryRead(session, issueId, owner);
        boolean canManage = mayManage(session, issueId, owner);
        boolean canRequest = canManage && !"CLOSED".equals(row.state()) && tasks.supportsCollaboration(issueId);
        return new IssueCollaboration.Tasks(tasks.forIssue(session.organizationId(), issueId), canRequest, canManage,
                canRequest ? tasks.targetDepartments(session.organizationId(), owner) : List.of());
    }

    @Override
    public List<IssueCollaboration.Task> received(RequestActor actor) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "READ", null)) return List.of();
        return tasks.received(session).stream().filter(task -> targetAccess(session, task, "READ")).toList();
    }

    @Override
    public CommandResult request(RequestActor actor, UUID issueId, String key, IssueCollaboration.Request input) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var row = cases.lock(session.organizationId(), issueId).orElseThrow(this::notFound);
        requirePrimaryRead(session, issueId, row.department());
        if (!mayManage(session, issueId, row.department())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var note = CommandRules.required(input.note(), 4000);
        var type = CommandRules.required(input.type(), 20);
        if (!TASK_TYPES.contains(type) || input.department() == null) throw invalid();
        boolean required = !Boolean.FALSE.equals(input.required());
        var hash = CommandRules.digest(input.department(), type, required, note, input.dueAt());
        return commands.once(session, "POST /issues/" + issueId + "/department-tasks", key, hash, 201, () -> {
            requireOpen(row);
            if (!tasks.supportsCollaboration(issueId)) throw conflict();
            boolean validDepartment = tasks.targetDepartments(session.organizationId(), row.department()).stream()
                    .anyMatch(department -> department.id().equals(input.department()));
            if (!validDepartment) throw invalid();
            var request = new IssueCollaboration.Request(input.department(), type, required, note, input.dueAt());
            var id = tasks.create(session, issueId, row.department(), request);
            tasks.addTransition(id, null, "REQUESTED", session.accountId(), null);
            return new CommandResult(id, null, 0L);
        });
    }

    @Override
    public CommandResult transition(RequestActor actor, UUID taskId, String command, IssueCollaboration.Transition input) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var task = tasks.find(session.organizationId(), taskId).orElseThrow(this::notFound);
        var row = cases.lock(session.organizationId(), task.issueId()).orElseThrow(this::notFound);
        boolean fromPrimary = "cancel".equals(command) || "request".equals(command);
        if (fromPrimary) {
            requirePrimaryRead(session, task.issueId(), row.department());
            if (!mayManage(session, task.issueId(), row.department())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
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
    public IssueCollaboration.Records records(RequestActor actor, UUID taskId) {
        var session = login.current(actor);
        var task = tasks.find(session.organizationId(), taskId).orElseThrow(this::notFound);
        var context = tasks.recordContext(session.organizationId(), task.issueId()).orElseThrow(this::notFound);
        boolean ownIssue = primaryRead(session, task.issueId(), context.department());
        if (!ownIssue && !targetAccess(session, task, "READ")) throw notFound();
        var entries = new ArrayList<>(tasks.entries(taskId));
        for (var reference : tasks.references(taskId)) {
            var source = cases.readablePublishedSource(session.organizationId(),
                    new IssueChange.Reference(reference.document(), reference.knowledge(), null));
            if (source.isPresent() && mayRead(session, source.get().resource(), source.get().type())) {
                entries.add(new IssueCollaboration.Entry(reference.id(), "REFERENCE", reference.usage(),
                        (reference.document() == null ? reference.knowledge() : reference.document()).toString()));
            }
        }
        boolean canRespond = !"CLOSED".equals(context.state()) && !ownIssue && targetAccess(session, task, "COMMENT");
        boolean writable = canRespond && isWorking(task.status());
        return new IssueCollaboration.Records(canRespond, writable, writable && context.decision() != null, entries);
    }

    @Override
    public UUID opinion(RequestActor actor, UUID taskId, IssueCollaboration.Opinion input) {
        var work = writableTask(actor, taskId);
        var stance = CommandRules.required(input.stance(), 20);
        if (!STANCES.contains(stance)) throw invalid();
        return tasks.addOpinion(work.task(), work.session().accountId(),
                new IssueCollaboration.Opinion(stance, CommandRules.required(input.body(), 4000)));
    }

    @Override
    public UUID action(RequestActor actor, UUID taskId, IssueCollaboration.Action input) {
        var work = writableTask(actor, taskId);
        if (work.row().decision() == null) throw conflict();
        return tasks.addAction(work.task(), work.session().accountId(), work.row().decision(),
                CommandRules.required(input.description(), 4000));
    }

    @Override
    public UUID reference(RequestActor actor, UUID taskId, IssueCollaboration.Reference input) {
        var work = writableTask(actor, taskId);
        var usage = CommandRules.required(input.usage(), 20);
        if (!REFERENCE_USES.contains(usage) || (input.document() == null) == (input.knowledge() == null)) throw invalid();
        var reason = "APPLIED".equals(usage) || input.reason() != null ? CommandRules.required(input.reason(), 2000) : null;
        var source = cases.publishedSource(work.session().organizationId(),
                new IssueChange.Reference(input.document(), input.knowledge(), reason)).orElseThrow(this::notFound);
        if (!mayRead(work.session(), source.resource(), source.type())) throw notFound();
        return tasks.addReference(work.task(), work.session().accountId(),
                new IssueCollaboration.Reference(input.document(), input.knowledge(), usage, reason), source.policyHash());
    }

    private Work writableTask(RequestActor actor, UUID taskId) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var task = tasks.find(session.organizationId(), taskId).orElseThrow(this::notFound);
        var row = cases.lock(session.organizationId(), task.issueId()).orElseThrow(this::notFound);
        requireTargetWrite(session, task);
        requireOpen(row);
        if (!isWorking(task.status())) throw conflict();
        return new Work(session, task, row);
    }

    private void requireTargetWrite(SessionContext session, IssueCollaboration.Task task) {
        if (!targetAccess(session, task, "READ")) throw notFound();
        if (!targetAccess(session, task, "COMMENT")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private boolean targetAccess(SessionContext session, IssueCollaboration.Task task, String action) {
        return auth.allowsTaskAccess(session, task.issueId(), task.id(), action);
    }

    private boolean primaryRead(SessionContext session, UUID id, UUID department) {
        return auth.hasRole(session, "READ", department) && mayRead(session, id, "ISSUE");
    }

    private void requirePrimaryRead(SessionContext session, UUID id, UUID department) {
        if (!primaryRead(session, id, department)) throw notFound();
    }

    private boolean mayRead(SessionContext session, UUID id, String type) {
        var access = auth.checkRead(session, id, type);
        return access.allowed() && !access.emergency();
    }

    private boolean mayManage(SessionContext session, UUID id, UUID department) {
        return auth.hasRole(session, "DECIDE", department) && auth.check(session, id, "ISSUE", "DECIDE").allowed();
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

    private void requireOpen(IssueCommandDao.LockedIssue row) {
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

    private record Work(SessionContext session, IssueCollaboration.Task task, IssueCommandDao.LockedIssue row) {}
}
