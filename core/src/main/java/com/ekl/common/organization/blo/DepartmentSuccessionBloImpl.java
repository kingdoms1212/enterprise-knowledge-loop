// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S019] 2026-11-29 조직 승계 시 폐지 부서 규칙을 승계 부서로 이관
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S060] 2026-12-09 acl DAO·BLO 직접 호출을 AccessHandOverService로 바꿈 (모듈 경계)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교)를 CommandBlo.locked 한 곳으로
package com.ekl.common.organization.blo;

import com.ekl.common.acl.AclResource;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.blo.AccessHandOverBlo;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.organization.DepartmentSuccession;
import com.ekl.common.organization.dao.DepartmentSuccessionDao;
import com.ekl.common.organization.dao.DirectoryDao;
import com.ekl.common.acl.dao.AclDao;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.document.dao.DocumentDao;
import com.ekl.common.folder.dao.FolderDao;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.support.CommandLock;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

@Component
class DepartmentSuccessionBloImpl implements DepartmentSuccessionBlo {
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final DepartmentSuccessionDao dao;
    private final AclDao policies;
    private final FolderDao folders;
    private final DocumentDao documents;
    private final DirectoryDao directory;
    private final AuditDao audit;
    private final AccessHandOverBlo access;

    DepartmentSuccessionBloImpl(AuthorizationBlo auth, CommandBlo commands, DepartmentSuccessionDao dao,
                                AclDao policies, FolderDao folders, DocumentDao documents, DirectoryDao directory,
                                AuditDao audit, AccessHandOverBlo access) {
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.policies = policies;
        this.folders = folders;
        this.documents = documents;
        this.directory = directory;
        this.audit = audit;
        this.access = access;
    }

    @Override
    public DepartmentSuccession.Dashboard list(SessionContext session) {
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
    public CommandResult create(SessionContext session, String key, DepartmentSuccession.Create input) {
        if (!manages(session)) throw forbidden();
        if (input.source() == null || input.successor() == null || input.effectiveAt() == null
                || input.source().equals(input.successor())) throw invalid();
        commands.lockWork(session.organizationId());
        return commands.once(session, "POST /org-change-events", key,
                CommandRules.digest(input.source(), input.successor(), input.effectiveAt().toInstant()), 201, () -> {
                    if (!dao.eligible(session.organizationId(), input.source(), input.successor())) throw conflict();
                    try {
                        var id = dao.create(session, input);
                        orgAudit(session, id, "ORG_SUCCESSION_REQUESTED");
                        return new CommandResult(id, null, 0L);
                    } catch (DuplicateKeyException duplicate) {
                        throw conflict();
                    }
                });
    }

    @Override
    public DepartmentSuccession.Event preview(SessionContext session, UUID id, DepartmentSuccession.Change input) {
        if (!manages(session)) throw forbidden();
        var event = locked(session, id, input.version());
        if (!"DRAFT".equals(event.state())) throw conflict();
        if (!dao.eligible(session.organizationId(), event.source(), event.successor())) throw conflict();
        var resources = policies.ownedBy(session.organizationId(), event.source());
        int restricted = (int) resources.stream().filter(r -> r.classification() == null || r.classification() >= 2).count();
        dao.transition(session, id, "PREVIEWED", resources.size(), restricted, hash(event, resources));
        return find(session, id);
    }

    @Override
    public DepartmentSuccession.Event approve(SessionContext session, UUID id, DepartmentSuccession.Approval input) {
        var event = locked(session, id, input.version());
        if (!"PREVIEWED".equals(event.state())) throw conflict();
        var person = access.person(session.organizationId(), session.accountId()).orElseThrow(this::forbidden);
        if (access.authorIsPerson(event.author(), person)) throw forbidden();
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
        if (!event.impactHash().equals(hash(event, policies.ownedBy(session.organizationId(), event.source())))) throw conflict();
        var comment = CommandRules.required(input.comment(), 2000);
        dao.approve(session, id, input.kind(), comment);
        dao.transition(session, id, approvals.isEmpty() ? "PREVIEWED" : "APPROVED", null, null, null);
        orgAudit(session, id, "ORG_SUCCESSION_APPROVED");
        return find(session, id);
    }

    @Override
    public DepartmentSuccession.Event apply(SessionContext session, UUID id, DepartmentSuccession.Change input) {
        if (!manages(session)) throw forbidden();
        var event = locked(session, id, input.version());
        commands.lockOrganization(session.organizationId());
        if (!"APPROVED".equals(event.state()) || !dao.inEffect(id) || dao.approvals(id).size() != 2
                || !dao.eligible(session.organizationId(), event.source(), event.successor())
                || !event.impactHash().equals(hash(event, policies.ownedBy(session.organizationId(), event.source())))) {
            throw conflict();
        }
        dao.apply(session, event);
        folders.deferTreeChecks(true);
        folders.transferBySuccession(id, event.successor());
        documents.transferBySuccession(id, event.successor());
        policies.transferBySuccession(id, event.successor());
        folders.deferTreeChecks(false);
        directory.closeDepartment(session.organizationId(), event.source());
        dao.transition(session, id, "APPLIED", null, null, null);
        commands.bumpPolicyEpoch(session.organizationId());
        var transferred = dao.transferred(id);
        // Design 7.8.3: rules naming the abolished department now name the successor (see AccessHandOverBlo).
        var from = transferred.isEmpty() ? null : directory.departmentPrincipal(session.organizationId(), event.source()).orElse(null);
        var to = from == null ? null : directory.ensureDepartmentPrincipal(session.organizationId(), event.successor());
        access.handOver(session, id, from, to, transferred);
        orgAudit(session, id, "ORG_SUCCESSION_APPLIED");
        return find(session, id);
    }

    @Override
    public DepartmentSuccession.Event cancel(SessionContext session, UUID id, DepartmentSuccession.Change input) {
        if (!manages(session)) throw forbidden();
        var event = locked(session, id, input.version());
        if ("APPLIED".equals(event.state()) || "CANCELLED".equals(event.state())) throw conflict();
        var reason = CommandRules.required(input.reason(), 2000);
        dao.transition(session, id, "CANCELLED", null, null, null);
        access.audit(session, id, "ORG_CHANGE", "ORG_SUCCESSION_CANCELLED", reason);
        return find(session, id);
    }

    @Override
    public List<DepartmentSuccession.Item> items(SessionContext session, UUID id) {
        var event = find(session, id);
        if (!policyManager(session) && !auth.hasRole(session, "DOCUMENT_MANAGE", event.successor())) throw missing();
        return dao.items(session.organizationId(), id);
    }

    private DepartmentSuccession.Event locked(SessionContext session, UUID id, Long version) {
        return commands.locked(session, CommandLock.WORK, () -> find(session, id), event -> {
        }, DepartmentSuccession.Event::version, version);
    }

    private void orgAudit(SessionContext session, UUID event, String action) {
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), action, "ORG_CHANGE", event));
    }

    private DepartmentSuccession.Event find(SessionContext session, UUID id) {
        return dao.find(session.organizationId(), id).orElseThrow(this::missing);
    }

    private String hash(DepartmentSuccession.Event event, List<AclResource> resources) {
        return HexFormat.of().formatHex(CommandRules.digest(event.source(), event.successor(), event.effectiveAt().toInstant(), resources));
    }

    private boolean manages(SessionContext session) { return auth.hasRole(session, "MANAGE_IDENTITY", null); }
    private boolean policyManager(SessionContext session) { return auth.hasRole(session, "MANAGE_POLICY", null); }

    private BusinessException invalid() { return new UnprocessableException(); }
    private BusinessException conflict() { return new ConflictException(); }
    private BusinessException forbidden() { return new ForbiddenException(); }
    private BusinessException missing() { return new NotFoundException(); }
}
