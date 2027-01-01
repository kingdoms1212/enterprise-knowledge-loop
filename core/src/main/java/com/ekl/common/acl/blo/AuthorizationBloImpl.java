// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S037] 2026-11-30 허용 범위 일괄 계산
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S090] 2026-12-30 목록 조회용 READ 필터(ReadFilter)
// [S109] 2027-01-01 조회용 행이 없는 참조·부모는 닫힘(목록 SQL과 같은 규칙, 목록·상세 판정 하나로)
package com.ekl.common.acl.blo;

import com.ekl.common.acl.AuthorizationDependency;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.AccessDecision;
import com.ekl.common.acl.ResourceReadScope;
import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.acl.ReadFilter;
import com.ekl.common.acl.SearchFilter;
import com.ekl.common.acl.dao.AuthorizationDao;
import com.ekl.common.acl.AuthorizationDimensionValue;
import com.ekl.common.acl.AuthorizationPolicy;
import com.ekl.common.acl.AuthorizationRule;
import com.ekl.framework.session.SessionContext;
import org.springframework.stereotype.Component;

@Component
class AuthorizationBloImpl implements AuthorizationBlo {
    private static final int MAX_POLICY_DEPTH = 128;
    private final AuthorizationDao dao;

    AuthorizationBloImpl(AuthorizationDao dao) {
        this.dao = dao;
    }

    @Override
    public AccessDecision checkRead(SessionContext session, UUID resourceId, String resourceType) {
        return check(session, resourceId, resourceType, "READ");
    }

    @Override
    public boolean hasRole(SessionContext session, String action, UUID departmentId) {
        return session.assignmentId() != null && dao.loadSubject(session)
                .filter(subject -> departmentId == null || departmentId.equals(subject.departmentId()))
                .filter(subject -> dao.loadActions(session.assignmentId()).contains(action)).isPresent();
    }

    @Override
    public AccessDecision check(SessionContext session, UUID resourceId, String resourceType, String action) {
        var actor = loadActor(session);
        return actor == null ? new AccessDecision(null, "ASSIGNMENT_REQUIRED", null, false)
                : check(new Direct(dao), actor, resourceId, resourceType, action);
    }

    @Override
    public Map<UUID, ResourceReadScope> readableScopes(SessionContext session, List<UUID> ids, String type) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        var actor = loadActor(session);
        if (actor == null || !actor.actions().contains("READ")) {
            return Map.of();
        }
        Map<UUID, ResourceReadScope> readable = new HashMap<>();
        var lookup = Batch.prefetch(dao, session.organizationId(), ids, List.of("READ"));
        for (var id : ids) {
            var result = check(lookup, actor, id, type, "READ");
            if (result.allowed() && !result.emergency()) {
                readable.put(id, result.scope());
            }
        }
        return Map.copyOf(readable);
    }

    @Override
    public List<ResourceSearchScope> searchableScopes(SessionContext session, List<UUID> ids, String type) {
        var actor = loadActor(session);
        if (actor == null || !actor.actions().containsAll(Set.of("READ", "SEARCH"))) {
            return List.of();
        }
        var scopes = new ArrayList<ResourceSearchScope>();
        // One query per kind of row for the whole candidate set instead of several per resource (review P2-7).
        var lookup = Batch.prefetch(dao, session.organizationId(), ids, List.of("READ", "SEARCH"));
        for (UUID id : ids) {
            var policy = lookup.policy(session.organizationId(), id).orElse(null);
            if (policy == null || !type.equals(policy.resourceType())) {
                continue;
            }
            var read = evaluate(lookup, actor, policy, "READ", new HashSet<>());
            if (read.allowed() && !read.emergency() && evaluate(lookup, actor, policy, "SEARCH", new HashSet<>()).allowed()) {
                scopes.add(new ResourceSearchScope(session.organizationId(), id, policy.aclId(), policy.revision()));
            }
        }
        return List.copyOf(scopes);
    }

    /** Values for search SQL: READ and SEARCH together (search needs both). */
    @Override
    public SearchFilter searchFilter(SessionContext session) {
        var organization = session.organizationId();
        var epoch = dao.loadEpoch(organization);
        var actor = loadActor(session);
        if (actor == null || actor.clearance() == null || actor.principals().isEmpty()
                || !actor.actions().containsAll(Set.of("READ", "SEARCH"))) {
            return SearchFilter.empty(organization, epoch);
        }
        var aces = foldAces(actor);
        var search = new HashSet<>(aces.granted().getOrDefault("READ", Set.of()));
        search.retainAll(aces.granted().getOrDefault("SEARCH", Set.of()));
        var deniedPath = new HashSet<>(aces.denied().getOrDefault("READ", Set.of()));
        deniedPath.addAll(aces.denied().getOrDefault("SEARCH", Set.of()));
        return new SearchFilter(organization, search, aces.granted().getOrDefault("READ", Set.of()), deniedPath,
                aces.granted(), aces.denied(), actor.clearance(), scopes(actor), epoch);
    }

    /**
     * READ for list SQL (the READ form of searchFilter): the same folding of ACEs, with READ alone on the resource
     * and its ancestors. Emergency ACEs are never a normal grant, so lists never show emergency access.
     */
    @Override
    public ReadFilter readFilter(SessionContext session) {
        return actionFilter(session, "READ");
    }

    @Override
    public ReadFilter actionFilter(SessionContext session, String action) {
        var organization = session.organizationId();
        var actor = loadActor(session);
        if (actor == null || actor.clearance() == null || actor.principals().isEmpty()
                || !actor.actions().contains(action)) {
            return ReadFilter.empty(action, organization);
        }
        var aces = foldAces(actor);
        return new ReadFilter(action, organization, aces.granted().getOrDefault(action, Set.of()),
                aces.denied().getOrDefault(action, Set.of()), aces.granted(), aces.denied(), actor.clearance(),
                scopes(actor));
    }

    /**
     * Folds the ACEs that name the subject's principals into ACL id sets. Same rules as evaluatePolicy: a DENY on an
     * ACL wins over its ALLOW, an emergency ACE is never a normal grant. Rules that depend on the resource (blocked,
     * classification, scope values, ancestor DENY, sources) are compared by the SQL with the values returned here.
     */
    private Folded foldAces(Actor actor) {
        Map<String, Set<UUID>> allowed = new HashMap<>();
        Map<String, Set<UUID>> denied = new HashMap<>();
        for (var ace : dao.loadAces(actor.organizationId(), actor.principals(), actor.actions())) {
            if ("DENY".equals(ace.effect())) {
                denied.computeIfAbsent(ace.action(), key -> new HashSet<>()).add(ace.aclId());
            } else if ("ALLOW".equals(ace.effect()) && ace.emergencyGrantId() == null) {
                allowed.computeIfAbsent(ace.action(), key -> new HashSet<>()).add(ace.aclId());
            }
        }
        Map<String, Set<UUID>> granted = new HashMap<>();
        allowed.forEach((action, acls) -> {
            var kept = new HashSet<>(acls);
            kept.removeAll(denied.getOrDefault(action, Set.of()));
            if (!kept.isEmpty()) granted.put(action, Set.copyOf(kept));
        });
        Map<String, Set<UUID>> deniedCopy = new HashMap<>();
        denied.forEach((action, acls) -> deniedCopy.put(action, Set.copyOf(acls)));
        return new Folded(Map.copyOf(granted), Map.copyOf(deniedCopy));
    }

    private static Set<SearchFilter.Scope> scopes(Actor actor) {
        return actor.scopes().stream().map(value -> new SearchFilter.Scope(value.dimension(), value.id()))
                .collect(java.util.stream.Collectors.toSet());
    }

    private record Folded(Map<String, Set<UUID>> granted, Map<String, Set<UUID>> denied) {
    }

    @Override
    public boolean allowsTaskAccess(SessionContext session, UUID caseId, UUID taskId, String action) {
        if (!Set.of("READ", "COMMENT").contains(action)) return false;
        var actor = loadActor(session);
        if (actor == null || !actor.actions().contains(action)) return false;
        var policy = dao.loadPolicy(session.organizationId(), caseId).orElse(null);
        if (policy == null || !"ISSUE".equals(policy.resourceType()) || policy.blocked()
                || actor.clearance() == null || policy.classification() == null
                || actor.clearance() < policy.classification()) return false;

        // A task grant authorizes the task projection only. It cannot satisfy generic source checks.
        var required = dao.loadPolicyScopes(caseId);
        return dimensionMatches(actor.scopes(), required, "CUSTOMER", policy.customerMode())
                && dimensionMatches(actor.scopes(), required, "PROJECT", policy.projectMode())
                && pathDenial(new Direct(dao), actor, policy, action, matchingRules(new Direct(dao), actor, policy, action)) == null
                && dao.hasTaskGrant(session.organizationId(), caseId, taskId, actor.departmentId(), action);
    }

    private Actor loadActor(SessionContext session) {
        if (session.assignmentId() == null) {
            return null;
        }
        var subject = dao.loadSubject(session).orElse(null);
        if (subject == null) {
            return null;
        }
        return new Actor(session.organizationId(), session.accountId(), subject.personId(), subject.departmentId(), subject.clearance(),
                Set.copyOf(dao.loadPrincipals(session, subject)), Set.copyOf(dao.loadActions(session.assignmentId())),
                Set.copyOf(dao.loadSubjectScopes(session)));
    }

    private AccessDecision check(Lookup lookup, Actor actor, UUID resourceId, String resourceType, String action) {
        var policy = lookup.policy(actor.organizationId(), resourceId).orElse(null);
        if (policy == null || !policy.resourceType().equals(resourceType)) {
            return new AccessDecision(null, "RESOURCE_NOT_FOUND", actor.personId(), false);
        }
        var result = evaluate(lookup, actor, policy, action, new HashSet<>());
        var scope = result.allowed()
                ? new ResourceReadScope(actor.organizationId(), resourceId, policy.aclId(), policy.revision())
                : null;
        return new AccessDecision(scope, result.reason(), actor.personId(), result.emergency());
    }

    private Outcome evaluate(Lookup lookup, Actor actor, AuthorizationPolicy policy, String action, Set<UUID> visited) {
        if (visited.size() >= MAX_POLICY_DEPTH || !visited.add(policy.resourceId())) {
            return Outcome.deny("INVALID_POLICY_PATH");
        }
        try {
            return evaluatePolicy(lookup, actor, policy, action, visited);
        } finally {
            visited.remove(policy.resourceId());
        }
    }

    private Outcome evaluatePolicy(Lookup lookup, Actor actor, AuthorizationPolicy policy, String action, Set<UUID> visited) {
        if (!actor.actions().contains(action)) {
            return Outcome.deny("ROLE_FORBIDDEN");
        }
        if (policy.blocked()) {
            return Outcome.deny("POLICY_BLOCKED");
        }
        // Same rule as the list SQL: a parent without its lookup path row is an invalid path.
        if (!policy.parentIndexed()) {
            return Outcome.deny("INVALID_POLICY_PATH");
        }
        if (actor.clearance() == null || policy.classification() == null
                || actor.clearance() < policy.classification()) {
            return Outcome.deny("CLEARANCE_REQUIRED");
        }

        var rules = matchingRules(lookup, actor, policy, action);
        var denied = pathDenial(lookup, actor, policy, action, rules);
        if (denied != null) {
            return Outcome.deny(denied);
        }
        var normalGrant = rules.stream().anyMatch(rule ->
                "ALLOW".equals(rule.effect()) && rule.emergencyGrantId() == null);
        var emergencyGrant = "READ".equals(action) && rules.stream().anyMatch(rule ->
                "ALLOW".equals(rule.effect()) && policy.resourceId().equals(rule.grantedResourceId())
                        && actor.accountId().equals(rule.requesterId()));
        if (!normalGrant && !emergencyGrant) {
            return Outcome.deny("ACL_ALLOW_REQUIRED");
        }
        var inScope = normalGrant && scopesMatch(lookup, actor, policy);
        if (!inScope && !emergencyGrant) {
            return Outcome.deny("OUT_OF_SCOPE");
        }

        for (var dependency : lookup.dependencies(policy.resourceId())) {
            // Same rule as the list SQL: a reference without its lookup row is closed, in lists and details alike.
            if (!dependency.indexed()) {
                return Outcome.deny("SOURCE_READ_REQUIRED");
            }
            var source = lookup.policy(actor.organizationId(), dependency.resourceId()).orElse(null);
            if (source == null) {
                return Outcome.deny("SOURCE_READ_REQUIRED");
            }
            var sourceRead = evaluate(lookup, actor, source, dependency.action(), visited);
            if (!sourceRead.allowed() || sourceRead.emergency()) {
                return Outcome.deny("SOURCE_READ_REQUIRED");
            }
        }
        return new Outcome(true, inScope ? action + "_ALLOWED" : "EMERGENCY_READ_ALLOWED", !inScope);
    }

    private List<AuthorizationRule> matchingRules(Lookup lookup, Actor actor, AuthorizationPolicy policy, String action) {
        return lookup.rules(actor.organizationId(), policy.aclId(), action).stream()
                .filter(rule -> actor.principals().contains(rule.principalId()))
                .toList();
    }

    private String pathDenial(Lookup lookup, Actor actor, AuthorizationPolicy root, String action, List<AuthorizationRule> rules) {
        var current = root;
        var path = new HashSet<UUID>();
        while (true) {
            if (path.size() >= MAX_POLICY_DEPTH || !path.add(current.resourceId())) {
                return "INVALID_POLICY_PATH";
            }
            if (rules.stream().anyMatch(rule -> "DENY".equals(rule.effect()))) {
                return "ACL_DENIED";
            }
            if (current.parentId() == null) {
                return null;
            }
            current = lookup.policy(actor.organizationId(), current.parentId()).orElse(null);
            if (current == null || current.blocked()) {
                return "INVALID_POLICY_PATH";
            }
            rules = matchingRules(lookup, actor, current, action);
        }
    }

    private boolean scopesMatch(Lookup lookup, Actor actor, AuthorizationPolicy policy) {
        var required = lookup.scopes(policy.resourceId());
        return dimensionMatches(actor.scopes(), required, "DEPARTMENT", policy.departmentMode())
                && dimensionMatches(actor.scopes(), required, "CUSTOMER", policy.customerMode())
                && dimensionMatches(actor.scopes(), required, "PROJECT", policy.projectMode());
    }

    private boolean dimensionMatches(Set<AuthorizationDimensionValue> actorScopes, List<AuthorizationDimensionValue> required,
                                     String dimension, String mode) {
        if ("NOT_APPLICABLE".equals(mode)) {
            return true;
        }
        return "RESTRICTED".equals(mode) && required.stream()
                .anyMatch(value -> value.dimension().equals(dimension) && actorScopes.contains(value));
    }

    /** Where evaluation reads policies, rules, scopes and dependencies. */
    private interface Lookup {
        java.util.Optional<AuthorizationPolicy> policy(UUID organization, UUID resource);

        List<AuthorizationRule> rules(UUID organization, UUID acl, String action);

        List<AuthorizationDimensionValue> scopes(UUID resource);

        List<AuthorizationDependency> dependencies(UUID resource);
    }

    /** One query per lookup: used for single checks. */
    private record Direct(AuthorizationDao dao) implements Lookup {
        public java.util.Optional<AuthorizationPolicy> policy(UUID organization, UUID resource) {
            return dao.loadPolicy(organization, resource);
        }

        public List<AuthorizationRule> rules(UUID organization, UUID acl, String action) {
            return dao.loadRules(organization, acl, action);
        }

        public List<AuthorizationDimensionValue> scopes(UUID resource) {
            return dao.loadPolicyScopes(resource);
        }

        public List<AuthorizationDependency> dependencies(UUID resource) {
            return dao.loadDependencies(resource);
        }
    }

    /**
     * Prefetched rows for a set of resources, filled lazily for parents and dependency sources. Rows are read in the
     * same transaction as single checks, so the decisions are the same; only the number of queries changes.
     */
    private static final class Batch implements Lookup {
        private final AuthorizationDao dao;
        private final Map<UUID, java.util.Optional<AuthorizationPolicy>> policies = new HashMap<>();
        private final Map<String, List<AuthorizationRule>> rules = new HashMap<>();
        private final Map<UUID, List<AuthorizationDimensionValue>> scopes = new HashMap<>();
        private final Map<UUID, List<AuthorizationDependency>> dependencies = new HashMap<>();

        private Batch(AuthorizationDao dao) {
            this.dao = dao;
        }

        static Batch prefetch(AuthorizationDao dao, UUID organization, List<UUID> ids, List<String> actions) {
            var batch = new Batch(dao);
            if (ids.isEmpty()) return batch;
            var loaded = dao.loadPolicies(organization, ids);
            ids.forEach(id -> batch.policies.put(id, java.util.Optional.ofNullable(loaded.get(id))));
            var acls = loaded.values().stream().map(AuthorizationPolicy::aclId).distinct().toList();
            if (!acls.isEmpty()) {
                var found = dao.loadRulesFor(organization, acls, actions);
                for (var acl : acls) {
                    for (var action : actions) {
                        batch.rules.put(acl + "|" + action, found.getOrDefault(acl + "|" + action, List.of()));
                    }
                }
            }
            var resources = List.copyOf(loaded.keySet());
            if (!resources.isEmpty()) {
                var foundScopes = dao.loadPolicyScopesFor(resources);
                var foundDependencies = dao.loadDependenciesFor(resources);
                resources.forEach(id -> {
                    batch.scopes.put(id, foundScopes.getOrDefault(id, List.of()));
                    batch.dependencies.put(id, foundDependencies.getOrDefault(id, List.of()));
                });
            }
            return batch;
        }

        public java.util.Optional<AuthorizationPolicy> policy(UUID organization, UUID resource) {
            return policies.computeIfAbsent(resource, id -> dao.loadPolicy(organization, id));
        }

        public List<AuthorizationRule> rules(UUID organization, UUID acl, String action) {
            return rules.computeIfAbsent(acl + "|" + action, key -> dao.loadRules(organization, acl, action));
        }

        public List<AuthorizationDimensionValue> scopes(UUID resource) {
            return scopes.computeIfAbsent(resource, dao::loadPolicyScopes);
        }

        public List<AuthorizationDependency> dependencies(UUID resource) {
            return dependencies.computeIfAbsent(resource, dao::loadDependencies);
        }
    }

    private record Actor(UUID organizationId, UUID accountId, UUID personId, UUID departmentId, Integer clearance,
                         Set<UUID> principals, Set<String> actions, Set<AuthorizationDimensionValue> scopes) {
    }

    private record Outcome(boolean allowed, String reason, boolean emergency) {
        private static Outcome deny(String reason) {
            return new Outcome(false, reason, false);
        }
    }
}
