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
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교)를 CommandBlo.locked 한 곳으로
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.core.issue.blo;

import com.ekl.core.issue.LockedIssue;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.acl.blo.PolicyRegistrationBlo;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;
import com.ekl.core.issue.dao.IssueDao;
import com.ekl.core.issue.KnowledgeReuse;
import com.ekl.common.support.CommandLock;
import org.springframework.stereotype.Component;

@Component
class IssueCommandBloImpl implements IssueCommandBlo {
    private static final String TYPE = "ISSUE";
    private static final Set<String> OUTCOME_RESULTS = Set.of("SUCCESS", "PARTIAL", "FAIL");
    private static final Set<String> LINK_TYPES = Set.of("DUPLICATE_OF", "RELATES_TO", "BLOCKS", "CAUSED_BY");
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final IssueDao dao;
    private final PolicyRegistrationBlo policies;
    private final KnowledgeReuse knowledge;

    IssueCommandBloImpl(AuthorizationBlo auth, CommandBlo commands, IssueDao dao,
                       PolicyRegistrationBlo policies, KnowledgeReuse knowledge) {
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.policies = policies;
        this.knowledge = knowledge;
    }

    @Override
    public long confirmTriage(SessionContext session, TriagedIssue issue, String fromState) {
        if (!dao.handlerInDepartment(session.organizationId(), issue.department(), issue.handler())) {
            throw new UnprocessableException();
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
            var failure = new ConflictException();
            failure.code(ErrorCode.PRIMARY_DEPARTMENT_CANNOT_READ);
            throw failure;
        }
    }

    /** CR94: a link is visible and creatable only by people who can read both issues. */
    @Override
    public CommandResult addLink(SessionContext session, UUID id, IssueChange.Link input) {
        commands.lockWork(session.organizationId());
        if (input == null || input.target() == null || !LINK_TYPES.contains(input.type())
                || "DUPLICATE_OF".equals(input.type())) {
            throw new UnprocessableException();
        }
        var note = input.note() == null || input.note().isBlank() ? null : CommandRules.required(input.note(), 2000);
        var row = dao.lock(session.organizationId(), id).orElseThrow(this::missing);
        requireLinkAccess(session, id, row);
        if (id.equals(input.target())) throw new UnprocessableException();
        dao.linkTarget(session.organizationId(), input.target()).orElseThrow(this::missing);
        if (!readable(session, input.target())) throw missing();
        if (dao.activeLink(id, input.target(), input.type())) throw new ConflictException();
        var link = dao.addLink(session, id, input.target(), input.type(), note);
        return new CommandResult(link, null, null);
    }

    @Override
    public CommandResult removeLink(SessionContext session, UUID id, UUID link, IssueChange.LinkRemoval input) {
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
    public CommandResult closeDuplicate(SessionContext session, UUID id, String key, IssueChange.Duplicate input) {
        commands.lockWork(session.organizationId());
        if (input == null || input.target() == null || id.equals(input.target())) {
            throw new UnprocessableException();
        }
        var note = input.note() == null || input.note().isBlank() ? null : CommandRules.required(input.note(), 2000);
        var row = dao.lock(session.organizationId(), id).orElseThrow(this::missing);
        requireLinkAccess(session, id, row);
        var hash = CommandRules.digest(input.target(), note, input.expectedVersion());
        return commands.once(session, "POST /issues/" + id + "/duplicate", key, hash, 200, () -> {
            CommandRules.requireVersion(row.version(), input.expectedVersion());
            if ("CLOSED".equals(row.state()) || dao.unfinishedTasks(id)) throw new ConflictException();
            var target = dao.linkTarget(session.organizationId(), input.target()).orElseThrow(this::missing);
            if (!readable(session, target.id())) throw missing();
            if ("DUPLICATE".equals(target.closedReason())) throw new ConflictException();
            dao.addLink(session, id, target.id(), "DUPLICATE_OF", note);
            dao.closeDuplicate(id, row.state(), row.version(), session.accountId(), note);
            return new CommandResult(id, null, row.version() + 1);
        });
    }

    /** Before triage the triage officer handles the issue; after triage the main department's DECIDE holders do. */
    private void requireLinkAccess(SessionContext session, UUID id, LockedIssue row) {
        if (!readable(session, id)) throw missing();
        boolean allowed = row.department() == null
                ? auth.hasRole(session, "VOICE_TRIAGE", null)
                : auth.hasRole(session, "DECIDE", row.department()) && auth.check(session, id, TYPE, "DECIDE").allowed();
        if (!allowed) throw new ForbiddenException();
    }

    private boolean readable(SessionContext session, UUID id) {
        var access = auth.checkRead(session, id, TYPE);
        return access.allowed() && !access.emergency();
    }

    private BusinessException missing() {
        return new NotFoundException();
    }

    @Override
    public IssueChange.HandlerOptions handlerOptions(SessionContext session, UUID id) {
        var row = dao.handlerContext(session.organizationId(), id)
                .orElseThrow(() -> new NotFoundException());
        if (row.department() == null) throw new ConflictException();
        requireDecisionAccess(session, id, row.department());
        if ("CLOSED".equals(row.state())) throw new ConflictException();
        return new IssueChange.HandlerOptions(row.handler(), dao.handlers(session.organizationId(), row.department()));
    }

    @Override
    public CommandResult changeHandler(SessionContext session, UUID id, IssueChange.Handler input) {
        var row = locked(session, id, input.expectedVersion());
        if ("CLOSED".equals(row.state())) throw new ConflictException();
        var reason = CommandRules.required(input.reason(), 2000);
        if (input.id() == null || !dao.handlerInDepartment(session.organizationId(), row.department(), input.id())) {
            throw new UnprocessableException();
        }
        var current = dao.handlerContext(session.organizationId(), id).orElseThrow();
        if (current.handler().equals(input.id())) throw new ConflictException();
        dao.changeHandler(id, input.id(), session.accountId(), reason);
        return new CommandResult(id, null, row.version() + 1);
    }

    @Override
    public CommandResult setKnowledge(SessionContext session, UUID id, IssueChange.KnowledgeSetting input) {
        var row = locked(session, id, input.expectedVersion());
        if (input.enabled() == null) throw new UnprocessableException();
        if ("CLOSED".equals(row.state())) throw new ConflictException();
        if (input.enabled() == row.knowledgeRequested()) return new CommandResult(id, null, row.version());
        dao.setKnowledge(id, row.version(), input.enabled(), session.accountId());
        return new CommandResult(id, null, row.version() + 1);
    }

    @Override
    public CommandResult decide(SessionContext session, UUID id, IssueChange.Decide input) {
        var row = locked(session, id, input.expectedVersion());
        if ("CLOSED".equals(row.state())) {
            throw new ConflictException();
        }
        if (input.analysis() != null && !dao.validAnalysis(id, input.analysis())) {
            throw new UnprocessableException();
        }
        var decision = CommandRules.required(input.decision(), 20_000);
        var reason = CommandRules.required(input.reason(), 2000);
        var revision = dao.addDecision(id, session.accountId(), row.decision(), input.analysis(), decision, reason);
        dao.recordDecision(id, row, revision, session.accountId());
        return new CommandResult(revision, null, row.version() + 1);
    }

    @Override
    public CommandResult close(SessionContext session, UUID id, String key, IssueChange.Close input) {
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
                throw new ConflictException();
            }
            var decision = closeDecision(session, id, row, type, note, outcome, reference);
            var nextRevision = row.version() + 1;
            dao.close(id, row, session.accountId(), decision, type, note, knowledge);
            UUID job = null;
            if (knowledge) {
                if ("NO_REPLY_NEEDED".equals(type)) {
                    dao.addOutcome(id, decision, new IssueChange.Outcome("NO_ACTION", note, null, null));
                }
                job = commands.enqueue("ISSUE", id, nextRevision, "KnowledgeDraftRequested", session.accountId(), null);
            }
            return new CommandResult(id, job, nextRevision);
        });
    }

    private UUID closeDecision(SessionContext session, UUID id, LockedIssue row, String type, String note,
                               IssueChange.Outcome outcome, IssueChange.Reference reference) {
        var actor = session.accountId();
        return switch (type) {
            case "NO_REPLY_NEEDED" -> {
                if (outcome != null || reference != null) {
                    throw new UnprocessableException();
                }
                var requiredNote = CommandRules.required(note, 2000);
                yield dao.addDecision(id, actor, row.decision(), null, requiredNote, "NO_REPLY_NEEDED");
            }
            case "RESOLVED" -> {
                if (outcome == null || outcome.result() == null || !OUTCOME_RESULTS.contains(outcome.result())
                        || reference != null) {
                    throw new UnprocessableException();
                }
                if (row.decision() == null) {
                    throw new ConflictException();
                }
                var summary = CommandRules.required(outcome.summary(), 20_000);
                dao.addOutcome(id, row.decision(),
                        new IssueChange.Outcome(outcome.result(), summary, outcome.applicability(), outcome.limitations()));
                yield row.decision();
            }
            case "AI_REFERENCE" -> {
                if (outcome != null || reference == null
                        || (reference.document() == null) == (reference.knowledge() == null)) {
                    throw new UnprocessableException();
                }
                var reason = CommandRules.required(reference.reason(), 2000);
                var source = dao.publishedSource(session.organizationId(), reference)
                        .orElseThrow(() -> new NotFoundException());
                var access = auth.checkRead(session, source.resource(), source.type());
                if (!access.allowed() || access.emergency()) {
                    throw new NotFoundException();
                }
                var decision = dao.addDecision(id, actor, row.decision(), null, reason, "AI_REFERENCE");
                dao.recordReference(id, actor, decision,
                        new IssueChange.Reference(reference.document(), reference.knowledge(), reason), source);
                if (reference.knowledge() != null) {
                    knowledge.recordReuse(reference.knowledge(), id, decision, reason, actor);
                }
                yield decision;
            }
            default -> throw new UnprocessableException();
        };
    }

    private LockedIssue locked(SessionContext session, UUID id) {
        commands.lockWork(session.organizationId());
        var row = lockRow(session, id);
        requireDecidable(session, id, row);
        return row;
    }

    /** Work lock, the issue row, decision access, then its version (CommandBlo.locked). */
    private LockedIssue locked(SessionContext session, UUID id, Long expectedVersion) {
        return commands.locked(session, CommandLock.WORK, () -> lockRow(session, id),
                row -> requireDecidable(session, id, row), LockedIssue::version, expectedVersion);
    }

    private LockedIssue lockRow(SessionContext session, UUID id) {
        return dao.lock(session.organizationId(), id).orElseThrow(NotFoundException::new);
    }

    private void requireDecidable(SessionContext session, UUID id, LockedIssue row) {
        if (row.department() == null) {
            if (!readable(session, id)) throw missing();
            throw new ConflictException();
        }
        requireDecisionAccess(session, id, row.department());
    }

    private void requireDecisionAccess(SessionContext session, UUID id, UUID department) {
        if (!auth.check(session, id, "ISSUE", "DECIDE").allowed()) {
            throw new NotFoundException();
        }
        if (!auth.hasRole(session, "DECIDE", department)) {
            throw new ForbiddenException();
        }
    }
}
