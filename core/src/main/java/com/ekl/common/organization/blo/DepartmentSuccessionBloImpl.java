// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S019] 2026-11-29 조직 승계 시 폐지 부서 규칙을 승계 부서로 이관
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.organization.blo;

import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.common.acl.blo.NoReaderBlo;
import com.ekl.common.acl.dao.PolicyChangeDao;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.organization.DepartmentSuccession;
import com.ekl.common.organization.dao.DepartmentSuccessionDao;
import com.ekl.common.support.CommandResult;
import com.ekl.common.support.CommandRules;
import com.ekl.common.support.service.CommandService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class DepartmentSuccessionBloImpl implements DepartmentSuccessionBlo {
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final DepartmentSuccessionDao dao;
    private final PolicyChangeDao policy;
    private final NoReaderBlo noReaders;
    private final PolicyGraphDao graph;

    DepartmentSuccessionBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                                DepartmentSuccessionDao dao, PolicyChangeDao policy, NoReaderBlo noReaders,
                                PolicyGraphDao graph) {
        this.graph = graph;
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.policy = policy;
        this.noReaders = noReaders;
    }

    @Override
    public DepartmentSuccession.Dashboard list(RequestActor actor) {
        var session = login.current(actor);
        boolean identity = manages(session);
        boolean controlsPolicy = policyManager(session);
        if (!identity && !controlsPolicy && !auth.hasRole(session, "DOCUMENT_MANAGE", null)) throw forbidden();
        var events = dao.events(session.organizationId()).stream()
                .filter(item -> identity || controlsPolicy || auth.hasRole(session, "DOCUMENT_MANAGE", item.source())
                        || auth.hasRole(session, "DOCUMENT_MANAGE", item.successor())).toList();
        var departments = dao.departments(session.organizationId());
        if (!identity && !controlsPolicy) {
            var visible = events.stream().flatMap(event -> java.util.stream.Stream.of(event.source(), event.successor())).toList();
            departments = departments.stream().filter(department -> visible.contains(department.id())).toList();
        }
        return new DepartmentSuccession.Dashboard(events, departments, identity, controlsPolicy);
    }

    @Override
    public CommandResult create(RequestActor actor, String key, DepartmentSuccession.Create input) {
        var session = login.current(actor);
        if (!manages(session)) throw forbidden();
        if (input.source() == null || input.successor() == null || input.effectiveAt() == null
                || input.source().equals(input.successor())) throw invalid();
        commands.lockWork(session.organizationId());
        return commands.once(session, "POST /org-change-events", key,
                CommandRules.digest(input.source(), input.successor(), input.effectiveAt().toInstant()), 201, () -> {
                    if (!dao.eligible(session.organizationId(), input.source(), input.successor())) throw conflict();
                    try {
                        var id = dao.create(session, input);
                        dao.audit(session, id, "ORG_SUCCESSION_REQUESTED");
                        return new CommandResult(id, null, 0L);
                    } catch (DuplicateKeyException duplicate) {
                        throw conflict();
                    }
                });
    }

    @Override
    public DepartmentSuccession.Event preview(RequestActor actor, UUID id, DepartmentSuccession.Change input) {
        var session = login.current(actor);
        if (!manages(session)) throw forbidden();
        var event = locked(session, id, input.version());
        if (!"DRAFT".equals(event.state())) throw conflict();
        if (!dao.eligible(session.organizationId(), event.source(), event.successor())) throw conflict();
        var resources = dao.resources(session.organizationId(), event.source());
        int restricted = (int) resources.stream().filter(r -> r.classification() == null || r.classification() >= 2).count();
        dao.transition(session, id, "PREVIEWED", resources.size(), restricted, hash(event, resources));
        return find(session, id);
    }

    @Override
    public DepartmentSuccession.Event approve(RequestActor actor, UUID id, DepartmentSuccession.Approval input) {
        var session = login.current(actor);
        var event = locked(session, id, input.version());
        if (!"PREVIEWED".equals(event.state())) throw conflict();
        var person = policy.person(session.organizationId(), session.accountId()).orElseThrow(this::forbidden);
        if (policy.authorIsPerson(event.author(), person)) throw forbidden();
        if ("SOURCE_OWNER".equals(input.kind())) {
            if (!auth.hasRole(session, "DOCUMENT_MANAGE", event.source())) throw forbidden();
        } else if ("POLICY".equals(input.kind())) {
            if (!policyManager(session)) throw forbidden();
        } else {
            throw invalid();
        }
        var approvals = dao.approvals(id);
        if (approvals.stream().anyMatch(approval -> person.equals(approval.person()) || input.kind().equals(approval.kind()))) {
            throw conflict();
        }
        if (!event.impactHash().equals(hash(event, dao.resources(session.organizationId(), event.source())))) throw conflict();
        var comment = CommandRules.required(input.comment(), 2000);
        dao.approve(session, id, input.kind(), comment);
        dao.transition(session, id, approvals.isEmpty() ? "PREVIEWED" : "APPROVED", null, null, null);
        dao.audit(session, id, "ORG_SUCCESSION_APPROVED");
        return find(session, id);
    }

    @Override
    public DepartmentSuccession.Event apply(RequestActor actor, UUID id, DepartmentSuccession.Change input) {
        var session = login.current(actor);
        if (!manages(session)) throw forbidden();
        var event = locked(session, id, input.version());
        commands.lockOrganization(session.organizationId());
        if (!"APPROVED".equals(event.state()) || !dao.inEffect(id) || dao.approvals(id).size() != 2
                || !dao.eligible(session.organizationId(), event.source(), event.successor())
                || !event.impactHash().equals(hash(event, dao.resources(session.organizationId(), event.source())))) {
            throw conflict();
        }
        dao.apply(session, event);
        dao.transition(session, id, "APPLIED", null, null, null);
        commands.bumpPolicyEpoch(session.organizationId());
        var transferred = dao.transferred(id);
        handOverAccess(session, event, transferred);
        if (!transferred.isEmpty()) {
            policy.syncIndexes(session.organizationId(), transferred);
            graph.refreshPaths(transferred);
        }
        noReaders.check(session.organizationId(), transferred, "ORG_CHANGE", id);
        dao.audit(session, id, "ORG_SUCCESSION_APPLIED");
        return find(session, id);
    }

    @Override
    public DepartmentSuccession.Event cancel(RequestActor actor, UUID id, DepartmentSuccession.Change input) {
        var session = login.current(actor);
        if (!manages(session)) throw forbidden();
        var event = locked(session, id, input.version());
        if ("APPLIED".equals(event.state()) || "CANCELLED".equals(event.state())) throw conflict();
        var reason = CommandRules.required(input.reason(), 2000);
        dao.transition(session, id, "CANCELLED", null, null, null);
        policy.audit(session, id, "ORG_CHANGE", "ORG_SUCCESSION_CANCELLED", reason);
        return find(session, id);
    }

    @Override
    public List<DepartmentSuccession.Item> items(RequestActor actor, UUID id) {
        var session = login.current(actor);
        var event = find(session, id);
        if (!policyManager(session) && !auth.hasRole(session, "DOCUMENT_MANAGE", event.successor())) throw missing();
        return dao.items(session.organizationId(), id);
    }

    /**
     * Design 7.8.3: rules that named the abolished department now name the successor, so transferred material keeps
     * a reader once the abolished department's assignments end. The two approvals of this event cover the change;
     * rules for other principals are kept as they are.
     */
    private void handOverAccess(SessionContext session, DepartmentSuccession.Event event, List<UUID> transferred) {
        var from = dao.departmentPrincipal(session.organizationId(), event.source()).orElse(null);
        if (from == null || transferred.isEmpty()) return;
        var to = dao.ensureDepartmentPrincipal(session.organizationId(), event.successor());
        var order = java.util.Comparator.comparing(com.ekl.common.acl.PolicyChange.Rule::principalId)
                .thenComparing(com.ekl.common.acl.PolicyChange.Rule::action)
                .thenComparing(com.ekl.common.acl.PolicyChange.Rule::effect)
                .thenComparing(com.ekl.common.acl.PolicyChange.Rule::validFrom)
                .thenComparing(com.ekl.common.acl.PolicyChange.Rule::expiresAt,
                        java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()));
        for (var id : transferred) {
            var resource = policy.find(session.organizationId(), id).orElse(null);
            if (resource == null) continue;
            var rules = policy.rules(resource.acl());
            if (rules.stream().noneMatch(rule -> from.equals(rule.principalId()))) continue;
            var replaced = rules.stream().map(rule -> from.equals(rule.principalId())
                    ? new com.ekl.common.acl.PolicyChange.Rule(to, rule.action(), rule.effect(), rule.validFrom(),
                            rule.expiresAt()) : rule).distinct().sorted(order).toList();
            var acl = policy.writeAcl(session, replaced);
            policy.updatePolicy(resource, acl, resource.parent(), resource.origin(), resource.inherit(), resource.directAcl(),
                    "OVERRIDE".equals(resource.origin()) ? "Department succession: access handed to successor" : null);
        }
    }

    private DepartmentSuccession.Event locked(SessionContext session, UUID id, Long version) {
        commands.lockWork(session.organizationId());
        var event = find(session, id);
        CommandRules.requireVersion(event.version(), version);
        return event;
    }

    private DepartmentSuccession.Event find(SessionContext session, UUID id) {
        return dao.find(session.organizationId(), id).orElseThrow(this::missing);
    }

    private String hash(DepartmentSuccession.Event event, List<DepartmentSuccessionDao.Resource> resources) {
        return HexFormat.of().formatHex(CommandRules.digest(event.source(), event.successor(), event.effectiveAt().toInstant(), resources));
    }

    private boolean manages(SessionContext session) { return auth.hasRole(session, "MANAGE_IDENTITY", null); }
    private boolean policyManager(SessionContext session) { return auth.hasRole(session, "MANAGE_POLICY", null); }

    private ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT); }
    private ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT); }
    private ResponseStatusException forbidden() { return new ResponseStatusException(HttpStatus.FORBIDDEN); }
    private ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
}
