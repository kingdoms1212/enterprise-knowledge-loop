// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S024] 2026-11-29 지식화를 종결 옵션으로
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.issue.blo;

import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.acl.service.PolicyRegistrationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;
import com.ekl.core.issue.dao.IssueCommandDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class IssueCommandBloImpl implements IssueCommandBlo {
    private static final String TYPE = "ISSUE";
    private static final Set<String> OUTCOME_RESULTS = Set.of("SUCCESS", "PARTIAL", "FAIL");
    private static final Set<String> LINK_TYPES = Set.of("DUPLICATE_OF", "RELATES_TO", "BLOCKS", "CAUSED_BY");
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final IssueCommandDao dao;
    private final PolicyRegistrationService policies;

    IssueCommandBloImpl(LoginService login, AuthorizationService auth, CommandService commands, IssueCommandDao dao,
                       PolicyRegistrationService policies) {
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.policies = policies;
    }

    @Override
    public long confirmTriage(SessionContext session, TriagedIssue issue, String fromState) {
        if (!dao.handlerInDepartment(session.organizationId(), issue.department(), issue.handler())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        // The main department becomes the owner: its template, with the received and main departments as relations.
        policies.rehome(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), issue.id(), TYPE,
                issue.department(), issue.classification(), null, issue.receivedDepartment(), issue.department()));
        dao.confirmTriage(session, issue, fromState);
        commands.bumpPolicyEpoch(session.organizationId());
        requireHandlerAccess(session, issue.id(), issue.department(), issue.handler());
        return issue.version() + 1;
    }

    /** The main-department handler must be able to open the issue after triage. */
    private void requireHandlerAccess(SessionContext session, UUID id, UUID department, UUID handler) {
        var context = dao.handlerSession(session.organizationId(), department, handler).orElse(null);
        var access = context == null ? null : auth.checkRead(context, id, TYPE);
        if (access == null || !access.allowed() || access.emergency()) {
            var failure = new ResponseStatusException(HttpStatus.CONFLICT);
            failure.getBody().setProperty("code", "PRIMARY_DEPARTMENT_CANNOT_READ");
            throw failure;
        }
    }

    /** CR94: a link is visible and creatable only by people who can read both issues. */
    @Override
    public CommandResult addLink(RequestActor actor, UUID id, IssueChange.Link input) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        if (input == null || input.target() == null || !LINK_TYPES.contains(input.type())
                || "DUPLICATE_OF".equals(input.type())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var note = input.note() == null || input.note().isBlank() ? null : CommandRules.required(input.note(), 2000);
        var row = dao.lock(session.organizationId(), id).orElseThrow(this::missing);
        requireLinkAccess(session, id, row);
        if (id.equals(input.target())) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        dao.linkTarget(session.organizationId(), input.target()).orElseThrow(this::missing);
        if (!readable(session, input.target())) throw missing();
        if (dao.activeLink(id, input.target(), input.type())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var link = dao.addLink(session, id, input.target(), input.type(), note);
        return new CommandResult(link, null, null);
    }

    @Override
    public CommandResult removeLink(RequestActor actor, UUID id, UUID link, IssueChange.LinkRemoval input) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var row = dao.lock(session.organizationId(), id).orElseThrow(this::missing);
        requireLinkAccess(session, id, row);
        var reason = CommandRules.required(input == null ? null : input.reason(), 2000);
        var found = dao.removableLink(session.organizationId(), id, link).orElseThrow(this::missing);
        dao.removeLink(found, session.accountId(), reason);
        return new CommandResult(found, null, null);
    }

    /** CR94: a duplicate close always records the DUPLICATE_OF link, before or after triage. */
    @Override
    public CommandResult closeDuplicate(RequestActor actor, UUID id, String key, IssueChange.Duplicate input) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        if (input == null || input.target() == null || id.equals(input.target())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var note = input.note() == null || input.note().isBlank() ? null : CommandRules.required(input.note(), 2000);
        var row = dao.lock(session.organizationId(), id).orElseThrow(this::missing);
        requireLinkAccess(session, id, row);
        var hash = CommandRules.digest(input.target(), note, input.expectedVersion());
        return commands.once(session, "POST /issues/" + id + "/duplicate", key, hash, 200, () -> {
            CommandRules.requireVersion(row.version(), input.expectedVersion());
            if ("CLOSED".equals(row.state()) || dao.unfinishedTasks(id)) throw new ResponseStatusException(HttpStatus.CONFLICT);
            var target = dao.linkTarget(session.organizationId(), input.target()).orElseThrow(this::missing);
            if (!readable(session, target.id())) throw missing();
            if ("DUPLICATE".equals(target.closedReason())) throw new ResponseStatusException(HttpStatus.CONFLICT);
            dao.addLink(session, id, target.id(), "DUPLICATE_OF", note);
            dao.closeDuplicate(id, row.state(), row.version(), session.accountId(), note);
            return new CommandResult(id, null, row.version() + 1);
        });
    }

    /** Before triage the triage officer handles the issue; after triage the main department's DECIDE holders do. */
    private void requireLinkAccess(SessionContext session, UUID id, IssueCommandDao.LockedIssue row) {
        if (!readable(session, id)) throw missing();
        boolean allowed = row.department() == null
                ? auth.hasRole(session, "VOICE_TRIAGE", null)
                : auth.hasRole(session, "DECIDE", row.department()) && auth.check(session, id, TYPE, "DECIDE").allowed();
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private boolean readable(SessionContext session, UUID id) {
        var access = auth.checkRead(session, id, TYPE);
        return access.allowed() && !access.emergency();
    }

    private ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @Override
    public IssueChange.HandlerOptions handlerOptions(RequestActor actor, UUID id) {
        var session = login.current(actor);
        var row = dao.handlerContext(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (row.department() == null) throw new ResponseStatusException(HttpStatus.CONFLICT);
        requireDecisionAccess(session, id, row.department());
        if ("CLOSED".equals(row.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return new IssueChange.HandlerOptions(row.handler(), dao.handlers(session.organizationId(), row.department()));
    }

    @Override
    public CommandResult changeHandler(RequestActor actor, UUID id, IssueChange.Handler input) {
        var session = login.current(actor);
        var row = locked(session, id);
        CommandRules.requireVersion(row.version(), input.expectedVersion());
        if ("CLOSED".equals(row.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var reason = CommandRules.required(input.reason(), 2000);
        if (input.id() == null || !dao.handlerInDepartment(session.organizationId(), row.department(), input.id())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var current = dao.handlerContext(session.organizationId(), id).orElseThrow();
        if (current.handler().equals(input.id())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        dao.changeHandler(id, input.id(), session.accountId(), reason);
        return new CommandResult(id, null, row.version() + 1);
    }

    @Override
    public CommandResult setKnowledge(RequestActor actor, UUID id, IssueChange.KnowledgeSetting input) {
        var session = login.current(actor);
        var row = locked(session, id);
        CommandRules.requireVersion(row.version(), input.expectedVersion());
        if (input.enabled() == null) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        if ("CLOSED".equals(row.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (input.enabled() == row.knowledgeRequested()) return new CommandResult(id, null, row.version());
        dao.setKnowledge(id, row.version(), input.enabled(), session.accountId());
        return new CommandResult(id, null, row.version() + 1);
    }

    @Override
    public CommandResult decide(RequestActor actor, UUID id, IssueChange.Decide input) {
        var session = login.current(actor);
        var row = locked(session, id);
        CommandRules.requireVersion(row.version(), input.expectedVersion());
        if ("CLOSED".equals(row.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (input.analysis() != null && !dao.validAnalysis(id, input.analysis())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var decision = CommandRules.required(input.decision(), 20_000);
        var reason = CommandRules.required(input.reason(), 2000);
        var revision = dao.addDecision(id, actor.accountId(), row.decision(), input.analysis(), decision, reason);
        dao.recordDecision(id, row, revision, actor.accountId());
        return new CommandResult(revision, null, row.version() + 1);
    }

    @Override
    public CommandResult close(RequestActor actor, UUID id, String key, IssueChange.Close input) {
        var session = login.current(actor);
        var row = locked(session, id);
        var type = CommandRules.required(input.type(), 40);
        var note = input.note() == null ? null : CommandRules.required(input.note(), 2000);
        var outcome = input.outcome();
        var reference = input.reference();
        var knowledge = input.keepAsKnowledge() == null ? row.knowledgeRequested() : input.keepAsKnowledge();
        var hash = CommandRules.digest(type, note, input.expectedVersion(), knowledge,
                outcome == null ? null : CommandRules.digest(outcome.result(), outcome.summary(), outcome.applicability(),
                        outcome.limitations()),
                reference == null ? null : CommandRules.digest(reference.document(), reference.knowledge(), reference.reason()));
        return commands.once(session, "POST /issues/" + id + "/close", key, hash, 200, () -> {
            CommandRules.requireVersion(row.version(), input.expectedVersion());
            if ("CLOSED".equals(row.state()) || dao.unfinishedTasks(id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            var decision = closeDecision(session, id, row, type, note, outcome, reference);
            var nextRevision = row.version() + 1;
            dao.close(id, row, actor.accountId(), decision, type, note, knowledge);
            UUID job = null;
            if (knowledge) {
                if ("NO_REPLY_NEEDED".equals(type)) {
                    dao.addOutcome(id, decision, new IssueChange.Outcome("NO_ACTION", note, null, null));
                }
                job = commands.enqueue("ISSUE", id, nextRevision, "KnowledgeDraftRequested", actor.accountId(), null);
            }
            return new CommandResult(id, job, nextRevision);
        });
    }

    private UUID closeDecision(SessionContext session, UUID id, IssueCommandDao.LockedIssue row, String type, String note,
                               IssueChange.Outcome outcome, IssueChange.Reference reference) {
        var actor = session.accountId();
        return switch (type) {
            case "NO_REPLY_NEEDED" -> {
                if (outcome != null || reference != null) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
                }
                var requiredNote = CommandRules.required(note, 2000);
                yield dao.addDecision(id, actor, row.decision(), null, requiredNote, "NO_REPLY_NEEDED");
            }
            case "RESOLVED" -> {
                if (outcome == null || outcome.result() == null || !OUTCOME_RESULTS.contains(outcome.result())
                        || reference != null) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
                }
                if (row.decision() == null) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT);
                }
                var summary = CommandRules.required(outcome.summary(), 20_000);
                dao.addOutcome(id, row.decision(),
                        new IssueChange.Outcome(outcome.result(), summary, outcome.applicability(), outcome.limitations()));
                yield row.decision();
            }
            case "AI_REFERENCE" -> {
                if (outcome != null || reference == null
                        || (reference.document() == null) == (reference.knowledge() == null)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
                }
                var reason = CommandRules.required(reference.reason(), 2000);
                var source = dao.publishedSource(session.organizationId(), reference)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                var access = auth.checkRead(session, source.resource(), source.type());
                if (!access.allowed() || access.emergency()) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND);
                }
                var decision = dao.addDecision(id, actor, row.decision(), null, reason, "AI_REFERENCE");
                dao.recordReference(id, actor, decision,
                        new IssueChange.Reference(reference.document(), reference.knowledge(), reason), source);
                yield decision;
            }
            default -> throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        };
    }

    private IssueCommandDao.LockedIssue locked(SessionContext session, UUID id) {
        commands.lockWork(session.organizationId());
        var row = dao.lock(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (row.department() == null) {
            if (!readable(session, id)) throw missing();
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        requireDecisionAccess(session, id, row.department());
        return row;
    }

    private void requireDecisionAccess(SessionContext session, UUID id, UUID department) {
        if (!auth.check(session, id, "ISSUE", "DECIDE").allowed()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!auth.hasRole(session, "DECIDE", department)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }
}
