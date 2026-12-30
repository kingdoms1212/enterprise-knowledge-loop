// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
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

import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.common.acl.PolicyChange;
import com.ekl.common.acl.PolicyChange.Rule;
import com.ekl.common.acl.dao.PolicyChangeDao;
import com.ekl.common.acl.dao.PolicyChangeDao.Resource;
import com.ekl.common.acl.dao.PolicyRegistrationDao;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Component
class PolicyChangeBloImpl implements PolicyChangeBlo {
    private static final Set<String> ACTIONS = Set.of("READ", "SEARCH", "DOWNLOAD", "WRITE",
            "DOCUMENT_UPLOAD", "DOCUMENT_MANAGE", "MANAGE_ACL");
    private static final Comparator<Rule> RULE_ORDER = Comparator.comparing(Rule::principalId).thenComparing(Rule::action)
            .thenComparing(Rule::effect).thenComparing(Rule::validFrom)
            .thenComparing(Rule::expiresAt, Comparator.nullsLast(Comparator.naturalOrder()));
    private static final OffsetDateTime START = OffsetDateTime.parse("1970-01-01T00:00:00Z");
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final PolicyChangeDao dao;
    private final PolicyRegistrationDao registration;
    private final JsonMapper json;
    private final NoReaderBlo noReaders;
    private final PolicyGraphDao graph;

    PolicyChangeBloImpl(LoginService login, AuthorizationService auth, CommandService commands, PolicyChangeDao dao,
                        PolicyRegistrationDao registration, JsonMapper json, NoReaderBlo noReaders,
                        PolicyGraphDao graph) {
        this.graph = graph;
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.registration = registration;
        this.json = json;
        this.noReaders = noReaders;
    }

    @Override
    public PolicyChange.View view(RequestActor actor, String kind, UUID id) {
        var session = login.current(actor);
        var resource = resource(session, kind, id);
        boolean edit = canEdit(session, resource);
        boolean move = canMove(session, resource);
        if (!edit && !move && !allowed(session, resource, "READ")) throw missing();
        var descendants = "FOLDER".equals(resource.type())
                ? dao.descendants(session.organizationId(), id).stream().map(Resource::id).toList() : List.<UUID>of();
        var folders = move ? dao.folders(session.organizationId(), resource.department()).stream()
                .filter(folder -> !folder.id().equals(id) && !descendants.contains(folder.id()))
                .filter(folder -> dao.find(session.organizationId(), folder.id()).filter(r -> canMove(session, r)).isPresent())
                .toList() : List.<PolicyChange.Folder>of();
        return new PolicyChange.View(resource.revision(), resource.rowVersion(), resource.origin(), edit,
                edit ? dao.rules(resource.acl()) : List.of(), edit ? dao.principals(session.organizationId()) : List.of(), folders);
    }

    @Override
    public PolicyChange.Preview preview(RequestActor actor, String kind, UUID id, PolicyChange.Edit edit) {
        var session = login.current(actor);
        var resource = resource(session, kind, id);
        requireEdit(session, resource);
        return preview(editPlan(resource, edit));
    }

    @Override
    public PolicyChange.Result apply(RequestActor actor, String kind, UUID id, PolicyChange.Apply request) {
        var session = login.current(actor);
        commands.lockOrganization(session.organizationId());
        var resource = resource(session, kind, id);
        requireEdit(session, resource);
        CommandRules.requireVersion(resource.revision(), request.version());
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
    public PolicyChange.Result move(RequestActor actor, String kind, UUID id, PolicyChange.Move request) {
        var session = login.current(actor);
        commands.lockOrganization(session.organizationId());
        var resource = resource(session, kind, id);
        if (!canMove(session, resource)) throw missing();
        if (request.folder() != null && !canMove(session, resource(session, "document-folders", request.folder()))) throw missing();
        CommandRules.requireVersion(resource.rowVersion(), request.version());
        var reason = CommandRules.required(request.reason(), 2000);
        var plan = movePlan(resource, request);
        if ("EXPAND".equals(plan.direction())) {
            return propose(session, plan, resource.type() + "_MOVE", json.writeValueAsString(request), reason);
        }
        execute(session, plan, reason);
        return new PolicyChange.Result(id, null, resource.rowVersion() + 1);
    }

    @Override
    public List<PolicyChange.Pending> pending(RequestActor actor) {
        return dao.pending(policyManager(actor).organizationId());
    }

    @Override
    public PolicyChange.Pending decide(RequestActor actor, UUID id, PolicyChange.Decision input) {
        var session = policyManager(actor);
        commands.lockOrganization(session.organizationId());
        var proposal = dao.lockProposal(session.organizationId(), id).orElseThrow(this::missing);
        CommandRules.requireVersion(proposal.version(), input.version());
        if (!"PENDING".equals(proposal.state())) throw conflict();
        var approver = registrationUser(session);
        if (dao.authorIsPerson(proposal.author(), approver)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var reason = CommandRules.required(input.reason(), 2000);
        String state;
        if ("REJECT".equals(input.decision())) {
            state = "REJECTED";
        } else if ("APPROVE".equals(input.decision())) {
            var source = dao.find(session.organizationId(), proposal.resource()).orElseThrow(this::conflict);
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
        dao.audit(session, plan.source().id(), plan.source().type(), type, "APPROVAL_REQUESTED");
        return new PolicyChange.Result(plan.source().id(), id, plan.source().revision());
    }

    private Plan editPlan(Resource resource, PolicyChange.Edit input) {
        if (input == null || resource.blocked() || dao.emergencyRule(resource.acl())) throw conflict();
        var previous = dao.rules(resource.acl());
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
        var path = dao.ancestorDenials(resource.organization(), resource.parent());
        return plan(resource, null, resource.parent(), sorted, descendants, movement, false, false, path, path);
    }

    private Plan movePlan(Resource source, PolicyChange.Move request) {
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
        if (inherit && (source.classification() > target.classification() || !dao.sameScope(source, target))) throw conflict();
        if (dao.emergencyRule(source.acl()) || (inherit && dao.emergencyRule(target.acl()))) throw conflict();
        var previous = dao.rules(source.acl());
        var next = inherit ? dao.rules(target.acl()) : previous;
        checkOwner(source, next);
        var fromPath = dao.ancestorDenials(source.organization(), source.parent());
        var toPath = dao.ancestorDenials(source.organization(), request.folder());
        boolean expansion = expands(previous, next) || !toPath.containsAll(fromPath);
        var direction = expansion ? "EXPAND" : previous.equals(next) && fromPath.equals(toPath) ? "NONE" : "NARROW";
        return plan(source, target, request.folder(), next, descendants, direction, true, inherit, fromPath, toPath);
    }

    private Plan plan(Resource source, Resource target, UUID parent, List<Rule> rules, List<Resource> descendants,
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
                : plan.move() ? source.acl() : dao.writeAcl(session, plan.rules());
        String origin = plan.inherit() ? "INHERITED" : plan.move() ? source.origin() : "OVERRIDE";
        boolean inherit = plan.inherit() || (plan.move() && source.inherit());
        if (plan.move()) {
            try {
                dao.move(source, plan.parent());
            } catch (DuplicateKeyException duplicate) {
                throw conflict();
            }
        }
        dao.updatePolicy(source, acl, plan.parent(), origin, inherit, null, "OVERRIDE".equals(origin) ? reason : null);
        var subtrees = new HashMap<UUID, List<Resource>>();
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
                if (dao.emergencyRule(child.acl())) throw conflict();
                UUID childAcl = child.acl();
                if ("INHERITED".equals(child.origin())) childAcl = parent.acl();
                if ("OVERRIDE".equals(child.origin()) && child.inherit()) {
                    var combined = new HashSet<>(dao.rules(parent.acl()));
                    if (child.directAcl() != null) combined.addAll(dao.rules(child.directAcl()));
                    childAcl = dao.writeAcl(session, combined.stream().sorted(RULE_ORDER).toList());
                }
                dao.updatePolicy(child, childAcl, child.parent(), child.origin(), child.inherit(), child.directAcl(),
                        "OVERRIDE".equals(child.origin()) ? dao.overrideReason(child.id()) : null);
                work.add(new Propagate(child.id(), childAcl));
            }
        }
        commands.bumpPolicyEpoch(session.organizationId());
        dao.syncIndexes(session.organizationId(), changed);
        graph.refreshPaths(changed);
        noReaders.check(session.organizationId(), changed, "ACL_CHANGE", null);
        dao.audit(session, source.id(), source.type(), plan.move() ? "DOCUMENT_LIBRARY_MOVE" : "ACL_CHANGE", "APPLIED");
    }

    private List<Resource> descendants(Resource resource) {
        return "FOLDER".equals(resource.type()) ? dao.descendants(resource.organization(), resource.id()) : List.of();
    }

    private List<Rule> normalize(Resource resource, List<Rule> entries, boolean adding) {
        if (entries == null) return List.of();
        if (entries.size() > 100) throw invalid();
        var rules = new ArrayList<Rule>();
        for (var rule : entries) {
            if (rule == null || rule.principalId() == null || rule.action() == null || !ACTIONS.contains(rule.action())
                    || !("ALLOW".equals(rule.effect()) || "DENY".equals(rule.effect()))
                    || !dao.principalExists(resource.organization(), rule.principalId())) throw invalid();
            var from = rule.validFrom() == null ? START : rule.validFrom().withOffsetSameInstant(ZoneOffset.UTC);
            var until = rule.expiresAt() == null ? null : rule.expiresAt().withOffsetSameInstant(ZoneOffset.UTC);
            if (until != null && !until.isAfter(from)) throw invalid();
            if (adding && "DENY".equals(rule.effect()) && (until != null || !dao.denyEnabled(resource.organization()))) {
                throw invalid();
            }
            rules.add(new Rule(rule.principalId(), rule.action(), rule.effect(), from, until));
        }
        return rules;
    }

    private void checkOwner(Resource resource, List<Rule> rules) {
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

    private boolean allowed(SessionContext session, Resource resource, String action) {
        var access = auth.check(session, resource.id(), resource.type(), action);
        return access.allowed() && !access.emergency();
    }

    private boolean canMove(SessionContext session, Resource resource) {
        return resource.department() != null && auth.hasRole(session, "DOCUMENT_MANAGE", resource.department())
                && allowed(session, resource, "DOCUMENT_MANAGE");
    }

    private void requireEdit(SessionContext session, Resource resource) {
        if (!canEdit(session, resource)) throw missing();
    }

    private boolean canEdit(SessionContext session, Resource resource) {
        return auth.hasRole(session, "MANAGE_POLICY", null) || allowed(session, resource, "MANAGE_ACL");
    }

    private SessionContext policyManager(RequestActor actor) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "MANAGE_POLICY", null)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return session;
    }

    private UUID registrationUser(SessionContext session) {
        return dao.person(session.organizationId(), session.accountId()).orElseThrow(this::missing);
    }

    private Resource resource(SessionContext session, String kind, UUID id) { return resource(session.organizationId(), kind, id); }

    private Resource resource(UUID organization, String kind, UUID id) {
        String type = switch (kind) {
            case "documents" -> "DOCUMENT";
            case "document-folders" -> "FOLDER";
            default -> throw missing();
        };
        return dao.find(organization, id).filter(resource -> type.equals(resource.type())).orElseThrow(this::missing);
    }

    private ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
    private ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT); }
    private ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT); }

    private record Propagate(UUID id, UUID acl) {}
    private record Plan(Resource source, Resource destination, UUID parent, List<Rule> rules, List<Resource> descendants,
                        String direction, boolean move, boolean inherit, String hash) {}
}
