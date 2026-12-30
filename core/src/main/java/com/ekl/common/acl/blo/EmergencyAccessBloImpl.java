// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl.blo;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.common.acl.EmergencyAccess;
import com.ekl.common.acl.PolicyChange;
import com.ekl.common.acl.dao.EmergencyAccessDao;
import com.ekl.common.acl.dao.EmergencyAccessDao.Entry;
import com.ekl.common.acl.dao.EmergencyAccessDao.Grant;
import com.ekl.common.acl.dao.PolicyChangeDao;
import com.ekl.common.acl.dao.PolicyChangeDao.Resource;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * CR87·CR88: request needs EMERGENCY_ACCESS_REQUEST and clearance at or above the resource level; decisions need
 * EMERGENCY_ACCESS_APPROVE and a different person. Approval swaps the resource ACL for one with a single expiring
 * READ·ALLOW row linked to the grant (no SEARCH, so search and RAG never use it); revocation swaps it back.
 */
@Component
class EmergencyAccessBloImpl implements EmergencyAccessBlo {
    private static final String REQUEST = "EMERGENCY_ACCESS_REQUEST";
    private static final String APPROVE = "EMERGENCY_ACCESS_APPROVE";
    private static final Comparator<UUID> UUID_ORDER = Comparator.naturalOrder();
    private static final Comparator<Entry> ENTRY_ORDER = Comparator.comparing(Entry::principalId, UUID_ORDER)
            .thenComparing(Entry::action).thenComparing(Entry::effect).thenComparing(Entry::validFrom)
            .thenComparing(Entry::expiresAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Entry::grant, Comparator.nullsFirst(UUID_ORDER));
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final EmergencyAccessDao dao;
    private final PolicyChangeDao policies;
    private final PolicyGraphDao graph;

    EmergencyAccessBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                           EmergencyAccessDao dao, PolicyChangeDao policies, PolicyGraphDao graph) {
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.policies = policies;
        this.graph = graph;
    }

    @Override
    public CommandResult request(RequestActor actor, EmergencyAccess.Request input) {
        var session = login.current(actor);
        if (!auth.hasRole(session, REQUEST, null)) throw forbidden();
        commands.lockWork(session.organizationId());
        if (input == null || input.resourceId() == null) throw invalid();
        var reason = CommandRules.required(input.reason(), 2000);
        int minutes = input.minutes() == null ? 240 : input.minutes();
        if (minutes < 1 || minutes > 1440) throw invalid();
        var resource = document(session, input.resourceId());
        var clearance = dao.assignmentClearance(session.assignmentId()).orElse(null);
        if (clearance == null || resource.classification() == null || clearance < resource.classification()) {
            throw forbidden();
        }
        var current = auth.checkRead(session, resource.id(), resource.type());
        if (current.allowed() && !current.emergency()) throw conflict();
        UUID id;
        try {
            id = dao.create(session.organizationId(), resource.id(), session.accountId(), reason, minutes);
        } catch (DuplicateKeyException duplicate) {
            throw conflict();
        }
        dao.audit(session.organizationId(), session.accountId(), resource.id(), resource.type(),
                "EMERGENCY_ACCESS_REQUESTED", id, resource.department());
        return new CommandResult(id, null, 0L);
    }

    @Override
    public List<EmergencyAccess.Item> list(RequestActor actor, String state) {
        var session = login.current(actor);
        boolean approver = auth.hasRole(session, APPROVE, null);
        var person = policies.person(session.organizationId(), session.accountId()).orElse(null);
        var now = OffsetDateTime.now();
        return dao.list(session.organizationId(), approver ? null : session.accountId(), state).stream().map(grant -> {
            boolean mine = grant.requester().equals(session.accountId());
            boolean samePerson = mine || (person != null && policies.authorIsPerson(grant.requester(), person));
            boolean expired = "APPROVED".equals(grant.state()) && !grant.expiresAt().isAfter(now);
            return new EmergencyAccess.Item(grant.id(), grant.resource(), grant.resourceType(), grant.ownerDepartment(),
                    grant.classification(), grant.requesterName(), grant.reason(), grant.minutes(), grant.state(),
                    expired, grant.createdAt(), grant.expiresAt(), grant.decisionReason(), grant.revokeReason(),
                    grant.rowVersion(), approver && !samePerson && "REQUESTED".equals(grant.state()),
                    "APPROVED".equals(grant.state()) && !expired && (approver || mine),
                    mine && "REQUESTED".equals(grant.state()));
        }).toList();
    }

    @Override
    public CommandResult decide(RequestActor actor, UUID id, EmergencyAccess.Decision input) {
        var session = login.current(actor);
        if (!auth.hasRole(session, APPROVE, null)) throw forbidden();
        commands.lockOrganization(session.organizationId());
        var grant = open(session, id, input == null ? null : input.expectedVersion(), "REQUESTED");
        var person = policies.person(session.organizationId(), session.accountId()).orElseThrow(this::forbidden);
        if (grant.requester().equals(session.accountId()) || policies.authorIsPerson(grant.requester(), person)) {
            throw forbidden();
        }
        if ("REJECT".equals(input.decision())) {
            dao.reject(grant, session.accountId(), CommandRules.required(input.reason(), 2000));
            dao.audit(session.organizationId(), session.accountId(), grant.resource(), grant.resourceType(),
                    "EMERGENCY_ACCESS_REJECTED", grant.id(), grant.ownerDepartmentId());
            return new CommandResult(id, null, grant.rowVersion() + 1);
        }
        if (!"APPROVE".equals(input.decision())) throw invalid();
        var resource = lockedDocument(session, grant.resource());
        var clearance = dao.accountClearance(session.organizationId(), grant.requester()).orElse(null);
        if (resource.blocked() || clearance == null || clearance < resource.classification()) throw conflict();
        var from = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        var until = from.plusMinutes(grant.minutes());
        var entries = new ArrayList<>(dao.entries(resource.acl()));
        entries.add(new Entry(dao.userPrincipal(session.organizationId(), grant.requester()), "READ", "ALLOW",
                from, until, grant.id()));
        entries.sort(ENTRY_ORDER);
        replaceAcl(session, resource, dao.writeEmergencyAcl(session.organizationId(), session.accountId(), entries));
        dao.approve(grant, session.accountId(), input.reason() == null || input.reason().isBlank() ? null
                : CommandRules.required(input.reason(), 2000), from, until);
        dao.audit(session.organizationId(), session.accountId(), grant.resource(), grant.resourceType(),
                "EMERGENCY_ACCESS_APPROVED", grant.id(), grant.ownerDepartmentId());
        return new CommandResult(id, null, grant.rowVersion() + 1);
    }

    @Override
    public CommandResult revoke(RequestActor actor, UUID id, EmergencyAccess.Close input) {
        var session = login.current(actor);
        commands.lockOrganization(session.organizationId());
        var grant = open(session, id, input == null ? null : input.expectedVersion(), "APPROVED");
        if (!grant.requester().equals(session.accountId()) && !auth.hasRole(session, APPROVE, null)) throw forbidden();
        var reason = CommandRules.required(input.reason(), 2000);
        var resource = lockedDocument(session, grant.resource());
        var remaining = dao.entries(resource.acl()).stream().filter(entry -> !id.equals(entry.grant()))
                .sorted(ENTRY_ORDER).toList();
        UUID acl;
        if (remaining.stream().anyMatch(entry -> entry.grant() != null)) {
            acl = dao.writeEmergencyAcl(session.organizationId(), session.accountId(), remaining);
        } else if ("INHERITED".equals(resource.origin()) && resource.parent() != null) {
            acl = dao.policyAcl(session.organizationId(), resource.parent()).orElseThrow(this::conflict);
        } else {
            acl = policies.writeAcl(session, remaining.stream().map(entry -> new PolicyChange.Rule(entry.principalId(),
                    entry.action(), entry.effect(), entry.validFrom(), entry.expiresAt())).toList());
        }
        replaceAcl(session, resource, acl);
        dao.revoke(grant, session.accountId(), reason);
        dao.audit(session.organizationId(), session.accountId(), grant.resource(), grant.resourceType(),
                "EMERGENCY_ACCESS_REVOKED", grant.id(), grant.ownerDepartmentId());
        return new CommandResult(id, null, grant.rowVersion() + 1);
    }

    @Override
    public CommandResult cancel(RequestActor actor, UUID id, EmergencyAccess.Close input) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var grant = open(session, id, input == null ? null : input.expectedVersion(), "REQUESTED");
        if (!grant.requester().equals(session.accountId())) throw forbidden();
        dao.cancel(grant);
        dao.audit(session.organizationId(), session.accountId(), grant.resource(), grant.resourceType(),
                "EMERGENCY_ACCESS_CANCELLED", grant.id(), grant.ownerDepartmentId());
        return new CommandResult(id, null, grant.rowVersion() + 1);
    }

    private void replaceAcl(SessionContext session, Resource resource, UUID acl) {
        policies.updatePolicy(resource, acl, resource.parent(), resource.origin(), resource.inherit(),
                resource.directAcl(), "OVERRIDE".equals(resource.origin()) ? policies.overrideReason(resource.id()) : null);
        commands.bumpPolicyEpoch(session.organizationId());
        policies.syncIndexes(session.organizationId(), List.of(resource.id()));
        graph.refreshPaths(List.of(resource.id()));
    }

    private Grant open(SessionContext session, UUID id, Long expected, String state) {
        var grant = dao.lock(session.organizationId(), id).orElseThrow(this::missing);
        boolean visible = grant.requester().equals(session.accountId()) || auth.hasRole(session, APPROVE, null);
        if (!visible) throw missing();
        CommandRules.requireVersion(grant.rowVersion(), expected);
        if (!state.equals(grant.state())) throw conflict();
        return grant;
    }

    /** MVP: documents only. Folders hold no content and other resources keep their own access screens. */
    private Resource document(SessionContext session, UUID id) {
        return policies.find(session.organizationId(), id).filter(resource -> "DOCUMENT".equals(resource.type()))
                .orElseThrow(this::missing);
    }

    private Resource lockedDocument(SessionContext session, UUID id) {
        dao.lockTarget(session.organizationId(), id).orElseThrow(this::conflict);
        var resource = policies.find(session.organizationId(), id).filter(r -> "DOCUMENT".equals(r.type()))
                .orElseThrow(this::conflict);
        if (resource.classification() == null) throw conflict();
        return resource;
    }

    private ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
    private ResponseStatusException forbidden() { return new ResponseStatusException(HttpStatus.FORBIDDEN); }
    private ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT); }
    private ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT); }
}
