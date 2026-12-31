// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교)를 CommandBlo.locked 한 곳으로
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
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
import com.ekl.common.acl.EmergencyAccessEntry;
import com.ekl.common.acl.EmergencyAccessGrantDetail;
import com.ekl.common.acl.dao.AclDao;
import com.ekl.common.acl.dao.AclRuleDao;
import com.ekl.common.acl.dao.PolicyChangeQueryDao;
import com.ekl.common.acl.PolicyChangeResource;
import com.ekl.common.acl.port.IndexPolicyPort;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.acl.PrincipalDirectory;
import com.ekl.common.acl.ClearanceDirectory;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.support.CommandLock;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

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
    private static final Comparator<EmergencyAccessEntry> ENTRY_ORDER = Comparator.comparing(EmergencyAccessEntry::principalId, UUID_ORDER)
            .thenComparing(EmergencyAccessEntry::action).thenComparing(EmergencyAccessEntry::effect).thenComparing(EmergencyAccessEntry::validFrom)
            .thenComparing(EmergencyAccessEntry::expiresAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(EmergencyAccessEntry::grant, Comparator.nullsFirst(UUID_ORDER));
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final EmergencyAccessDao dao;
    private final PolicyChangeQueryDao policies;
    private final AclDao resourcePolicies;
    private final AclRuleDao aclRules;
    private final PrincipalDirectory directory;
    private final ClearanceDirectory people;
    private final IndexPolicyPort index;
    private final AuditDao audit;
    private final PolicyGraphDao graph;

    EmergencyAccessBloImpl(AuthorizationBlo auth, CommandBlo commands, EmergencyAccessDao dao,
                           PolicyChangeQueryDao policies, AclDao resourcePolicies, AclRuleDao aclRules,
                           PrincipalDirectory directory, ClearanceDirectory people, IndexPolicyPort index, AuditDao audit,
                           PolicyGraphDao graph) {
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.policies = policies;
        this.resourcePolicies = resourcePolicies;
        this.aclRules = aclRules;
        this.directory = directory;
        this.people = people;
        this.index = index;
        this.audit = audit;
        this.graph = graph;
    }

    @Override
    public CommandResult request(SessionContext session, EmergencyAccess.Request input) {
        if (!auth.hasRole(session, REQUEST, null)) throw forbidden();
        commands.lockWork(session.organizationId());
        if (input == null || input.resourceId() == null) throw invalid();
        var reason = CommandRules.required(input.reason(), 2000);
        int minutes = input.minutes() == null ? 240 : input.minutes();
        if (minutes < 1 || minutes > 1440) throw invalid();
        var resource = document(session, input.resourceId());
        var clearance = people.assignmentClearance(session.assignmentId()).orElse(null);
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
        emergencyAudit(session.organizationId(), session.accountId(), resource.id(), resource.type(),
                "EMERGENCY_ACCESS_REQUESTED", id, resource.department());
        return new CommandResult(id, null, 0L);
    }

    @Override
    public List<EmergencyAccess.Item> list(SessionContext session, String state) {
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
    public CommandResult decide(SessionContext session, UUID id, EmergencyAccess.Decision input) {
        if (!auth.hasRole(session, APPROVE, null)) throw forbidden();
        var grant = open(session, CommandLock.ORGANIZATION, id, input == null ? null : input.expectedVersion(), "REQUESTED");
        var person = policies.person(session.organizationId(), session.accountId()).orElseThrow(this::forbidden);
        if (grant.requester().equals(session.accountId()) || policies.authorIsPerson(grant.requester(), person)) {
            throw forbidden();
        }
        if ("REJECT".equals(input.decision())) {
            dao.reject(grant, session.accountId(), CommandRules.required(input.reason(), 2000));
            emergencyAudit(session.organizationId(), session.accountId(), grant.resource(), grant.resourceType(),
                    "EMERGENCY_ACCESS_REJECTED", grant.id(), grant.ownerDepartmentId());
            return new CommandResult(id, null, grant.rowVersion() + 1);
        }
        if (!"APPROVE".equals(input.decision())) throw invalid();
        var resource = lockedDocument(session, grant.resource());
        var clearance = people.accountClearance(session.organizationId(), grant.requester()).orElse(null);
        if (resource.blocked() || clearance == null || clearance < resource.classification()) throw conflict();
        var from = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        var until = from.plusMinutes(grant.minutes());
        var entries = new ArrayList<>(aclRules.entries(resource.acl()));
        entries.add(new EmergencyAccessEntry(directory.userPrincipal(session.organizationId(), grant.requester()), "READ", "ALLOW",
                from, until, grant.id()));
        entries.sort(ENTRY_ORDER);
        replaceAcl(session, resource, aclRules.writeEmergencyAcl(session.organizationId(), session.accountId(), entries));
        dao.approve(grant, session.accountId(), input.reason() == null || input.reason().isBlank() ? null
                : CommandRules.required(input.reason(), 2000), from, until);
        emergencyAudit(session.organizationId(), session.accountId(), grant.resource(), grant.resourceType(),
                "EMERGENCY_ACCESS_APPROVED", grant.id(), grant.ownerDepartmentId());
        return new CommandResult(id, null, grant.rowVersion() + 1);
    }

    @Override
    public CommandResult revoke(SessionContext session, UUID id, EmergencyAccess.Close input) {
        var grant = open(session, CommandLock.ORGANIZATION, id, input == null ? null : input.expectedVersion(), "APPROVED");
        if (!grant.requester().equals(session.accountId()) && !auth.hasRole(session, APPROVE, null)) throw forbidden();
        var reason = CommandRules.required(input.reason(), 2000);
        var resource = lockedDocument(session, grant.resource());
        var remaining = aclRules.entries(resource.acl()).stream().filter(entry -> !id.equals(entry.grant()))
                .sorted(ENTRY_ORDER).toList();
        UUID acl;
        if (remaining.stream().anyMatch(entry -> entry.grant() != null)) {
            acl = aclRules.writeEmergencyAcl(session.organizationId(), session.accountId(), remaining);
        } else if ("INHERITED".equals(resource.origin()) && resource.parent() != null) {
            acl = resourcePolicies.policyAcl(session.organizationId(), resource.parent()).orElseThrow(this::conflict);
        } else {
            acl = aclRules.writeAcl(session, remaining.stream().map(entry -> new PolicyChange.Rule(entry.principalId(),
                    entry.action(), entry.effect(), entry.validFrom(), entry.expiresAt())).toList());
        }
        replaceAcl(session, resource, acl);
        dao.revoke(grant, session.accountId(), reason);
        emergencyAudit(session.organizationId(), session.accountId(), grant.resource(), grant.resourceType(),
                "EMERGENCY_ACCESS_REVOKED", grant.id(), grant.ownerDepartmentId());
        return new CommandResult(id, null, grant.rowVersion() + 1);
    }

    @Override
    public CommandResult cancel(SessionContext session, UUID id, EmergencyAccess.Close input) {
        var grant = open(session, CommandLock.WORK, id, input == null ? null : input.expectedVersion(), "REQUESTED");
        if (!grant.requester().equals(session.accountId())) throw forbidden();
        dao.cancel(grant);
        emergencyAudit(session.organizationId(), session.accountId(), grant.resource(), grant.resourceType(),
                "EMERGENCY_ACCESS_CANCELLED", grant.id(), grant.ownerDepartmentId());
        return new CommandResult(id, null, grant.rowVersion() + 1);
    }

    private void replaceAcl(SessionContext session, PolicyChangeResource resource, UUID acl) {
        resourcePolicies.updatePolicy(resource.id(), acl, resource.parent(), resource.origin(), resource.inherit(),
                resource.directAcl(), "OVERRIDE".equals(resource.origin()) ? policies.overrideReason(resource.id()) : null);
        commands.bumpPolicyEpoch(session.organizationId());
        index.syncPolicies(session.organizationId(), List.of(resource.id()));
        graph.refreshPaths(List.of(resource.id()));
    }

    private void emergencyAudit(UUID organization, UUID actor, UUID resource, String type, String action, UUID grant,
                                UUID department) {
        audit.record(AuditEvent.allow(organization, actor, action, type, resource).reason(action)
                .after("emergency_grant_id", grant, "notify_department_id", department));
    }

    private EmergencyAccessGrantDetail open(SessionContext session, CommandLock lock, UUID id, Long expected,
                                            String state) {
        var grant = commands.locked(session, lock, () -> dao.lock(session.organizationId(), id)
                .orElseThrow(this::missing), found -> {
            boolean visible = found.requester().equals(session.accountId()) || auth.hasRole(session, APPROVE, null);
            if (!visible) throw missing();
        }, EmergencyAccessGrantDetail::rowVersion, expected);
        if (!state.equals(grant.state())) throw conflict();
        return grant;
    }

    /** MVP: documents only. Folders hold no content and other resources keep their own access screens. */
    private PolicyChangeResource document(SessionContext session, UUID id) {
        return policies.find(session.organizationId(), id).filter(resource -> "DOCUMENT".equals(resource.type()))
                .orElseThrow(this::missing);
    }

    private PolicyChangeResource lockedDocument(SessionContext session, UUID id) {
        resourcePolicies.lockTarget(session.organizationId(), id).orElseThrow(this::conflict);
        var resource = policies.find(session.organizationId(), id).filter(r -> "DOCUMENT".equals(r.type()))
                .orElseThrow(this::conflict);
        if (resource.classification() == null) throw conflict();
        return resource;
    }

    private BusinessException missing() { return new NotFoundException(); }
    private BusinessException forbidden() { return new ForbiddenException(); }
    private BusinessException conflict() { return new ConflictException(); }
    private BusinessException invalid() { return new UnprocessableException(); }
}
