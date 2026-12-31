// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교)를 CommandBlo.locked 한 곳으로
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.common.acl.blo;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.PolicyChangeProposal;
import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.common.acl.PolicyChange;
import com.ekl.common.acl.PolicyChange.Rule;
import com.ekl.common.acl.dao.PolicyChangeDao;
import com.ekl.common.acl.dao.PolicyChangeQueryDao;
import com.ekl.common.acl.PolicyChangeResource;
import com.ekl.common.acl.dao.AclDao;
import com.ekl.common.acl.dao.AclRuleDao;
import com.ekl.common.acl.port.IndexPolicyPort;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.acl.DocumentPlacement;
import com.ekl.common.acl.FolderPlacement;
import com.ekl.common.acl.dao.PolicyRegistrationDao;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.support.CommandLock;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class PolicyChangeBloImpl implements PolicyChangeBlo {
    private static final Set<String> ACTIONS = Set.of("READ", "SEARCH", "DOWNLOAD", "WRITE",
            "DOCUMENT_UPLOAD", "DOCUMENT_MANAGE", "MANAGE_ACL");
    private static final Comparator<Rule> RULE_ORDER = Comparator.comparing(Rule::principalId).thenComparing(Rule::action)
            .thenComparing(Rule::effect).thenComparing(Rule::validFrom)
            .thenComparing(Rule::expiresAt, Comparator.nullsLast(Comparator.naturalOrder()));
    private static final OffsetDateTime START = OffsetDateTime.parse("1970-01-01T00:00:00Z");
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final PolicyChangeDao dao;
    private final PolicyChangeQueryDao queries;
    private final AclDao policies;
    private final AclRuleDao aclRules;
    private final FolderPlacement folders;
    private final DocumentPlacement documents;
    private final IndexPolicyPort index;
    private final AuditDao audit;
    private final PolicyRegistrationDao registration;
    private final JsonMapper json;
    private final NoReaderBlo noReaders;
    private final PolicyGraphDao graph;

    PolicyChangeBloImpl(AuthorizationBlo auth, CommandBlo commands, PolicyChangeDao dao, PolicyChangeQueryDao queries,
                        AclDao policies, AclRuleDao aclRules, FolderPlacement folders, DocumentPlacement documents,
                        IndexPolicyPort index, AuditDao audit, PolicyRegistrationDao registration, JsonMapper json,
                        NoReaderBlo noReaders, PolicyGraphDao graph) {
        this.graph = graph;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.queries = queries;
        this.policies = policies;
        this.aclRules = aclRules;
        this.folders = folders;
        this.documents = documents;
        this.index = index;
        this.audit = audit;
        this.registration = registration;
        this.json = json;
        this.noReaders = noReaders;
    }

    @Override
    public PolicyChange.View view(SessionContext session, String kind, UUID id) {
        var resource = resource(session, kind, id);
        boolean edit = canEdit(session, resource);
        boolean move = canMove(session, resource);
        if (!edit && !move && !allowed(session, resource, "READ")) throw missing();
        var descendants = "FOLDER".equals(resource.type())
                ? queries.descendants(session.organizationId(), id).stream().map(PolicyChangeResource::id).toList() : List.<UUID>of();
        var folders = move ? queries.folders(session.organizationId(), resource.department()).stream()
                .filter(folder -> !folder.id().equals(id) && !descendants.contains(folder.id()))
                .filter(folder -> queries.find(session.organizationId(), folder.id()).filter(r -> canMove(session, r)).isPresent())
                .toList() : List.<PolicyChange.Folder>of();
        return new PolicyChange.View(resource.revision(), resource.rowVersion(), resource.origin(), edit,
                edit ? queries.rules(resource.acl()) : List.of(), edit ? queries.principals(session.organizationId()) : List.of(), folders);
    }

    @Override
    public PolicyChange.Preview preview(SessionContext session, String kind, UUID id, PolicyChange.Edit edit) {
        var resource = resource(session, kind, id);
        requireEdit(session, resource);
        return preview(editPlan(resource, edit));
    }

    @Override
    public PolicyChange.Result apply(SessionContext session, String kind, UUID id, PolicyChange.Apply request) {
        var resource = commands.locked(session, CommandLock.ORGANIZATION, () -> resource(session, kind, id),
                found -> requireEdit(session, found), PolicyChangeResource::revision, request.version());
        var plan = editPlan(resource, request.edit());
        var reason = CommandRules.required(request.reason(), 2000);
        if (!plan.hash().equals(request.previewHash())) throw conflict();
        if ("NONE".equals(plan.direction())) return new PolicyChange.Result(id, null, resource.revision());
        if ("EXPAND".equals(plan.direction())) {
            return propose(session, plan, "ACL_RULES", json.writeValueAsString(request.edit()), reason);
        }
        execute(session, plan, reason);
        return new PolicyChange.Result(id, null, resource.revision() + 1);
    }

    @Override
    public PolicyChange.Result move(SessionContext session, String kind, UUID id, PolicyChange.Move request) {
        var resource = commands.locked(session, CommandLock.ORGANIZATION, () -> resource(session, kind, id), found -> {
            if (!canMove(session, found)) throw missing();
            if (request.folder() != null && !canMove(session, resource(session, "document-folders", request.folder()))) {
                throw missing();
            }
        }, PolicyChangeResource::rowVersion, request.version());
        var reason = CommandRules.required(request.reason(), 2000);
        var plan = movePlan(resource, request);
        if ("EXPAND".equals(plan.direction())) {
            return propose(session, plan, resource.type() + "_MOVE", json.writeValueAsString(request), reason);
        }
        execute(session, plan, reason);
        return new PolicyChange.Result(id, null, resource.rowVersion() + 1);
    }

    @Override
    public List<PolicyChange.Pending> pending(SessionContext session) {
        return dao.pending(policyManager(session).organizationId());
    }

    @Override
    public PolicyChange.Pending decide(SessionContext session, UUID id, PolicyChange.Decision input) {
        policyManager(session);
        var proposal = commands.locked(session, CommandLock.ORGANIZATION,
                () -> dao.lockProposal(session.organizationId(), id).orElseThrow(this::missing), found -> {
                }, PolicyChangeProposal::version, input.version());
        if (!"PENDING".equals(proposal.state())) throw conflict();
        var approver = registrationUser(session);
        if (queries.authorIsPerson(proposal.author(), approver)) throw new ForbiddenException();
        var reason = CommandRules.required(input.reason(), 2000);
        String state;
        if ("REJECT".equals(input.decision())) {
            state = "REJECTED";
        } else if ("APPROVE".equals(input.decision())) {
            var source = queries.find(session.organizationId(), proposal.resource()).orElseThrow(this::conflict);
            var plan = "ACL_RULES".equals(proposal.type())
                    ? editPlan(source, json.readValue(proposal.payload(), PolicyChange.Edit.class))
                    : movePlan(source, json.readValue(proposal.payload(), PolicyChange.Move.class));
            if (!HexFormat.of().formatHex(proposal.hash()).equals(plan.hash())) throw conflict();
            execute(session, plan, proposal.reason());
            state = "APPLIED";
        } else {
            throw invalid();
        }
        dao.decide(session, proposal, state, reason);
        return dao.proposalSummary(session.organizationId(), id).orElseThrow(this::missing);
    }

    private PolicyChange.Result propose(SessionContext session, Plan plan, String type, String payload, String reason) {
        var id = dao.propose(session, plan.source(), type, plan.hash(), payload, reason);
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), type, plan.source().type(),
                plan.source().id()).reason("APPROVAL_REQUESTED"));
        return new PolicyChange.Result(plan.source().id(), id, plan.source().revision());
    }

    private Plan editPlan(PolicyChangeResource resource, PolicyChange.Edit input) {
        if (input == null || resource.blocked() || queries.emergencyRule(resource.acl())) throw conflict();
        var previous = queries.rules(resource.acl());
        var next = new HashSet<>(previous);
        var additions = normalize(resource, input.add(), true);
        var removals = normalize(resource, input.remove(), false);
        if (!next.containsAll(removals)) throw conflict();
        if (!Boolean.TRUE.equals(input.detach()) && resource.inherit() && resource.parent() != null
                && (!additions.isEmpty() || !removals.isEmpty())) throw conflict();
        next.removeAll(removals);
        next.addAll(additions);
        var sorted = next.stream().sorted(RULE_ORDER).toList();
        checkOwner(resource, sorted);
        var descendants = descendants(resource);
        String movement = sorted.equals(previous) ? "NONE" : expands(previous, sorted) ? "EXPAND" : "NARROW";
        if (Boolean.TRUE.equals(input.detach()) && resource.inherit() && resource.parent() != null) movement = "EXPAND";
        var path = queries.ancestorDenials(resource.organization(), resource.parent());
        return plan(resource, null, resource.parent(), sorted, descendants, movement, false, false, path, path);
    }

    private Plan movePlan(PolicyChangeResource source, PolicyChange.Move request) {
        if (source.blocked() || Objects.equals(source.parent(), request.folder())) throw conflict();
        var descendants = descendants(source);
        if (source.id().equals(request.folder()) || descendants.stream().anyMatch(r -> r.id().equals(request.folder()))) {
            throw conflict();
        }
        var target = request.folder() == null ? null
                : resource(source.organization(), "document-folders", request.folder());
        if (target != null && (!source.department().equals(target.department()) || target.blocked())) throw invalid();
        boolean independent = "OVERRIDE".equals(source.origin()) && !source.inherit();
        boolean keep = independent && !Boolean.FALSE.equals(request.keepOverride());
        if ("OVERRIDE".equals(source.origin()) && source.inherit()) throw conflict();
        boolean inherit = target != null && !keep;
        if (target == null && "INHERITED".equals(source.origin())) throw conflict();
        if (inherit && (source.classification() > target.classification() || !queries.sameScope(source, target))) throw conflict();
        if (queries.emergencyRule(source.acl()) || (inherit && queries.emergencyRule(target.acl()))) throw conflict();
        var previous = queries.rules(source.acl());
        var next = inherit ? queries.rules(target.acl()) : previous;
        checkOwner(source, next);
        var fromPath = queries.ancestorDenials(source.organization(), source.parent());
        var toPath = queries.ancestorDenials(source.organization(), request.folder());
        boolean expansion = expands(previous, next) || !toPath.containsAll(fromPath);
        var direction = expansion ? "EXPAND" : previous.equals(next) && fromPath.equals(toPath) ? "NONE" : "NARROW";
        return plan(source, target, request.folder(), next, descendants, direction, true, inherit, fromPath, toPath);
    }

    private Plan plan(PolicyChangeResource source, PolicyChangeResource target, UUID parent, List<Rule> rules, List<PolicyChangeResource> descendants,
                      String direction, boolean move, boolean inherit, Set<Rule> oldPath, Set<Rule> newPath) {
        var hash = HexFormat.of().formatHex(CommandRules.digest("policy-preview-v1", source, target, parent,
                json.writeValueAsString(rules), descendants, move, inherit, direction,
                json.writeValueAsString(oldPath.stream().sorted(RULE_ORDER).toList()),
                json.writeValueAsString(newPath.stream().sorted(RULE_ORDER).toList())));
        return new Plan(source, target, parent, rules, descendants, direction, move, inherit, hash);
    }

    private void execute(SessionContext session, Plan plan, String reason) {
        var source = plan.source();
        UUID acl = plan.inherit() ? plan.destination().acl()
                : plan.move() ? source.acl() : aclRules.writeAcl(session, plan.rules());
        String origin = plan.inherit() ? "INHERITED" : plan.move() ? source.origin() : "OVERRIDE";
        boolean inherit = plan.inherit() || (plan.move() && source.inherit());
        if (plan.move()) {
            try {
                if ("FOLDER".equals(source.type())) {
                    folders.move(source.id(), plan.parent());
                } else {
                    documents.move(source.id(), plan.parent());
                }
            } catch (DuplicateKeyException duplicate) {
                throw conflict();
            }
        }
        policies.updatePolicy(source.id(), acl, plan.parent(), origin, inherit, null, "OVERRIDE".equals(origin) ? reason : null);
        var subtrees = new HashMap<UUID, List<PolicyChangeResource>>();
        for (var child : plan.descendants()) {
            subtrees.computeIfAbsent(child.parent(), unused -> new ArrayList<>()).add(child);
        }
        var work = new ArrayDeque<Propagate>();
        var changed = new ArrayList<UUID>();
        work.add(new Propagate(source.id(), acl));
        while (!work.isEmpty()) {
            var parent = work.removeFirst();
            changed.add(parent.id());
            for (var child : subtrees.getOrDefault(parent.id(), List.of())) {
                if (queries.emergencyRule(child.acl())) throw conflict();
                UUID childAcl = child.acl();
                if ("INHERITED".equals(child.origin())) childAcl = parent.acl();
                if ("OVERRIDE".equals(child.origin()) && child.inherit()) {
                    var combined = new HashSet<>(queries.rules(parent.acl()));
                    if (child.directAcl() != null) combined.addAll(queries.rules(child.directAcl()));
                    childAcl = aclRules.writeAcl(session, combined.stream().sorted(RULE_ORDER).toList());
                }
                policies.updatePolicy(child.id(), childAcl, child.parent(), child.origin(), child.inherit(), child.directAcl(),
                        "OVERRIDE".equals(child.origin()) ? queries.overrideReason(child.id()) : null);
                work.add(new Propagate(child.id(), childAcl));
            }
        }
        commands.bumpPolicyEpoch(session.organizationId());
        index.syncPolicies(session.organizationId(), changed);
        graph.refreshPaths(changed);
        noReaders.check(session.organizationId(), changed, "ACL_CHANGE", null);
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(),
                plan.move() ? "DOCUMENT_LIBRARY_MOVE" : "ACL_CHANGE", source.type(), source.id()).reason("APPLIED"));
    }

    private List<PolicyChangeResource> descendants(PolicyChangeResource resource) {
        return "FOLDER".equals(resource.type()) ? queries.descendants(resource.organization(), resource.id()) : List.of();
    }

    private List<Rule> normalize(PolicyChangeResource resource, List<Rule> entries, boolean adding) {
        if (entries == null) return List.of();
        if (entries.size() > 100) throw invalid();
        var rules = new ArrayList<Rule>();
        for (var rule : entries) {
            if (rule == null || rule.principalId() == null || rule.action() == null || !ACTIONS.contains(rule.action())
                    || !("ALLOW".equals(rule.effect()) || "DENY".equals(rule.effect()))
                    || !queries.principalExists(resource.organization(), rule.principalId())) throw invalid();
            var from = rule.validFrom() == null ? START : rule.validFrom().withOffsetSameInstant(ZoneOffset.UTC);
            var until = rule.expiresAt() == null ? null : rule.expiresAt().withOffsetSameInstant(ZoneOffset.UTC);
            if (until != null && !until.isAfter(from)) throw invalid();
            if (adding && "DENY".equals(rule.effect()) && (until != null || !queries.denyEnabled(resource.organization()))) {
                throw invalid();
            }
            rules.add(new Rule(rule.principalId(), rule.action(), rule.effect(), from, until));
        }
        return rules;
    }

    private void checkOwner(PolicyChangeResource resource, List<Rule> rules) {
        if (resource.department() == null || resource.classification() == null) throw conflict();
        var owner = registration.departmentPrincipal(resource.organization(), resource.department()).orElseThrow(this::conflict);
        boolean allow = rules.stream().anyMatch(r -> r.principalId().equals(owner) && "ALLOW".equals(r.effect())
                && "READ".equals(r.action()) && r.expiresAt() == null && !r.validFrom().isAfter(OffsetDateTime.now()));
        boolean denied = rules.stream().anyMatch(r -> r.principalId().equals(owner) && "DENY".equals(r.effect())
                && "READ".equals(r.action()));
        if (!allow || denied) throw conflict();
    }

    private boolean expands(List<Rule> before, List<Rule> after) {
        return after.stream().anyMatch(rule -> "ALLOW".equals(rule.effect()) && !before.contains(rule))
                || before.stream().anyMatch(rule -> "DENY".equals(rule.effect()) && !after.contains(rule));
    }

    private PolicyChange.Preview preview(Plan plan) {
        int folders = (int) plan.descendants().stream().filter(r -> "FOLDER".equals(r.type())).count();
        int kept = (int) plan.descendants().stream().filter(r -> "OVERRIDE".equals(r.origin()) && r.inherit()).count();
        int overrides = (int) plan.descendants().stream().filter(r -> "OVERRIDE".equals(r.origin()) && !r.inherit()).count();
        return new PolicyChange.Preview(plan.direction(), plan.hash(), plan.source().revision(), folders,
                plan.descendants().size() - folders, kept, overrides);
    }

    private boolean allowed(SessionContext session, PolicyChangeResource resource, String action) {
        var access = auth.check(session, resource.id(), resource.type(), action);
        return access.allowed() && !access.emergency();
    }

    private boolean canMove(SessionContext session, PolicyChangeResource resource) {
        return resource.department() != null && auth.hasRole(session, "DOCUMENT_MANAGE", resource.department())
                && allowed(session, resource, "DOCUMENT_MANAGE");
    }

    private void requireEdit(SessionContext session, PolicyChangeResource resource) {
        if (!canEdit(session, resource)) throw missing();
    }

    private boolean canEdit(SessionContext session, PolicyChangeResource resource) {
        return auth.hasRole(session, "MANAGE_POLICY", null) || allowed(session, resource, "MANAGE_ACL");
    }

    private SessionContext policyManager(SessionContext session) {
        if (!auth.hasRole(session, "MANAGE_POLICY", null)) throw new ForbiddenException();
        return session;
    }

    private UUID registrationUser(SessionContext session) {
        return queries.person(session.organizationId(), session.accountId()).orElseThrow(this::missing);
    }

    private PolicyChangeResource resource(SessionContext session, String kind, UUID id) { return resource(session.organizationId(), kind, id); }

    private PolicyChangeResource resource(UUID organization, String kind, UUID id) {
        String type = switch (kind) {
            case "documents" -> "DOCUMENT";
            case "document-folders" -> "FOLDER";
            default -> throw missing();
        };
        return queries.find(organization, id).filter(resource -> type.equals(resource.type())).orElseThrow(this::missing);
    }

    private BusinessException missing() { return new NotFoundException(); }
    private BusinessException conflict() { return new ConflictException(); }
    private BusinessException invalid() { return new UnprocessableException(); }

    private record Propagate(UUID id, UUID acl) {}
    private record Plan(PolicyChangeResource source, PolicyChangeResource destination, UUID parent, List<Rule> rules, List<PolicyChangeResource> descendants,
                        String direction, boolean move, boolean inherit, String hash) {}
}
