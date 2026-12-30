// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S022] 2026-11-29 배포 대상 미리보기
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
package com.ekl.core.distribution.blo;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.distribution.DistributionPlan;
import com.ekl.core.distribution.DistributionPreview;
import com.ekl.core.distribution.dao.DistributionCommandDao;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class DistributionCommandBloImpl implements DistributionCommandBlo {
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final DistributionCommandDao dao;

    DistributionCommandBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                               DistributionCommandDao dao) {
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
    }

    @Override
    public CommandResult create(RequestActor actor, String key, DistributionPlan input) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "DISTRIBUTE", null)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (input.version() == null || input.departments() == null || input.departments().isEmpty()
                || input.departments().size() > 30 || input.departments().stream().anyMatch(Objects::isNull)
                || input.excludedOrEmpty().size() > 30 || input.excludedOrEmpty().stream().anyMatch(Objects::isNull)
                || input.excludedOrEmpty().stream().anyMatch(input.departments()::contains)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var reason = CommandRules.required(input.reason(), 2000);
        var departments = input.departments().stream().distinct().sorted().toList();
        var excluded = input.excludedOrEmpty().stream().distinct().sorted().toList();
        commands.lockWork(session.organizationId());
        if (dao.lockPublishedVersion(session.organizationId(), input.version()).isEmpty()
                || !auth.check(session, input.version(), "KNOWLEDGE_VERSION", "DISTRIBUTE").allowed()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var hash = CommandRules.digest(input.version(), departments, reason, input.ackRequired(),
                input.descendants(), excluded);
        return commands.once(session, "POST /distributions", key, hash, 202, () -> {
            for (var department : departments) {
                if (!dao.withinApprovedDepartment(session.organizationId(), input.version(), department)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT);
                }
            }
            var id = UUID.randomUUID();
            dao.create(id, input.version(), actor.accountId(), reason, input.ackRequired());
            try {
                departments.forEach(department -> dao.addTarget(id, input.version(), department,
                        input.descendants(), false));
                excluded.forEach(department -> dao.addTarget(id, input.version(), department, false, true));
            } catch (DuplicateKeyException exception) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            dao.enqueuePlan(id, actor.accountId());
            var job = commands.enqueue("DISTRIBUTION", id, 1, "DistributionRequested", actor.accountId(), input.version());
            return new CommandResult(id, job, 1L);
        });
    }

    @Override
    public java.util.List<com.ekl.core.distribution.TargetDepartmentNode> departments(RequestActor actor) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "DISTRIBUTE", null)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return dao.departments(session.organizationId());
    }

    /** Counts only (3.8.4): readable, outside the sharing scope, or below the classification. Grants nothing. */
    @Override
    public DistributionPreview.Result preview(RequestActor actor, DistributionPreview.Request input) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "DISTRIBUTE", null)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (input == null || input.version() == null || input.departments() == null || input.departments().isEmpty()
                || input.departments().size() > 30 || input.departments().stream().anyMatch(Objects::isNull)
                || (input.excluded() != null && (input.excluded().size() > 30
                    || input.excluded().stream().anyMatch(Objects::isNull)))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var level = dao.versionClassification(session.organizationId(), input.version()).orElse(null);
        if (level == null || !auth.check(session, input.version(), "KNOWLEDGE_VERSION", "DISTRIBUTE").allowed()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var departments = dao.expand(session.organizationId(), input.departments().stream().distinct().toList(),
                Boolean.TRUE.equals(input.includeDescendants()), input.excluded() == null ? List.of() : input.excluded());
        if (departments.size() > 500) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        var members = departments.isEmpty() ? List.<DistributionCommandDao.Member>of()
                : dao.members(session.organizationId(),
                        departments.stream().map(DistributionCommandDao.TargetDepartment::id).toList());
        var people = new HashSet<UUID>();
        var readers = new HashSet<UUID>();
        var belowLevel = new HashSet<UUID>();
        var rows = new ArrayList<DistributionPreview.Department>();
        for (var department : departments) {
            int total = 0;
            int readable = 0;
            int outside = 0;
            int clearance = 0;
            for (var member : members) {
                if (!member.departmentId().equals(department.id())) continue;
                var user = member.context().accountId();
                total++;
                people.add(user);
                var read = auth.checkRead(member.context(), input.version(), "KNOWLEDGE_VERSION");
                if (read.allowed() && !read.emergency()) {
                    readable++;
                    readers.add(user);
                } else if (member.clearance() == null || member.clearance() < level) {
                    clearance++;
                    belowLevel.add(user);
                } else {
                    outside++;
                }
            }
            rows.add(new DistributionPreview.Department(department.id(), department.name(),
                    dao.withinApprovedDepartment(session.organizationId(), input.version(), department.id()),
                    total, readable, outside, clearance));
        }
        belowLevel.removeAll(readers);
        int outOfScope = (int) people.stream().filter(user -> !readers.contains(user) && !belowLevel.contains(user)).count();
        return new DistributionPreview.Result(rows, people.size(), readers.size(), outOfScope, belowLevel.size());
    }

    @Override
    public CommandResult redeliver(RequestActor actor, UUID id, String key) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var distribution = dao.lock(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!auth.check(session, distribution.version(), "KNOWLEDGE_VERSION", "DISTRIBUTE").allowed()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return commands.once(session, "POST /distributions/" + id + "/redeliver", key, CommandRules.digest(id),
                202, () -> {
                    if (!("FAILED".equals(distribution.state()) || "PARTIAL_FAILED".equals(distribution.state()))
                            || !dao.canRetry(id)) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT);
                    }
                    dao.bumpRevision(id, distribution.revision());
                    var revision = distribution.revision() + 1;
                    var job = commands.enqueue("DISTRIBUTION", id, revision, "DistributionRedeliveryRequested",
                            actor.accountId(), distribution.version());
                    return new CommandResult(id, job, revision);
                });
    }

    @Override
    public OffsetDateTime acknowledge(RequestActor actor, UUID id) {
        var session = login.current(actor);
        if (session.assignmentId() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        commands.lockWork(session.organizationId());
        var version = dao.lockReceipt(session, id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var read = auth.checkRead(session, version, "KNOWLEDGE_VERSION");
        if (!read.allowed() || read.emergency()
                || !auth.check(session, version, "KNOWLEDGE_VERSION", "ACKNOWLEDGE").allowed()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return dao.acknowledge(id, actor.accountId());
    }

    @Override
    public void planAutomatic(SessionContext session, UUID version, UUID department, String reason) {
        if (!dao.withinApprovedDepartment(session.organizationId(), version, department)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        var id = UUID.randomUUID();
        dao.createAuto(id, version, session.accountId(), reason);
        dao.addTarget(id, version, department);
    }

    @Override
    public UUID queueAutomatic(SessionContext session, UUID version) {
        var id = dao.plannedAuto(version).orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        dao.enqueuePlan(id, session.accountId());
        return commands.enqueue("DISTRIBUTION", id, 1, "DistributionRequested", session.accountId(), version);
    }

    @Override
    public void withdrawVersion(SessionContext session, UUID version) {
        dao.withdrawVersion(session.organizationId(), version, session.accountId());
    }
}
