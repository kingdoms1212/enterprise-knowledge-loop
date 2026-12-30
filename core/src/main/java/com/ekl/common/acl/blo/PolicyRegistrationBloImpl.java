// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.common.acl.blo;

import com.ekl.common.acl.PolicyRegistrationTemplate;
import java.util.stream.Collectors;
import java.util.List;

import com.ekl.common.acl.dao.AclDao;
import com.ekl.common.acl.dao.AclRuleDao;
import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.acl.dao.PolicyRegistrationDao;
import com.ekl.common.acl.PolicyRegistrationRule;
import com.ekl.framework.blo.CommandRules;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class PolicyRegistrationBloImpl implements PolicyRegistrationBlo {
    private final PolicyRegistrationDao dao;
    private final AclDao policies;
    private final AclRuleDao aclRules;
    private final AuditDao audit;
    private final PolicyGraphDao graph;

    PolicyRegistrationBloImpl(PolicyRegistrationDao dao, AclDao policies, AclRuleDao aclRules, AuditDao audit,
                              PolicyGraphDao graph) {
        this.dao = dao;
        this.policies = policies;
        this.aclRules = aclRules;
        this.audit = audit;
        this.graph = graph;
    }

    @Override
    public void register(ResourcePolicyRegistration registration) {
        requireDepartment(registration);
        policies.registerResource(registration);
        if (registration.parentId() != null) {
            if (!policies.inherit(registration)) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            graph.refreshPaths(List.of(registration.resourceId()));
            return;
        }
        var selected = selectTemplate(registration);
        var template = selected.template();
        var acl = writeAcl(registration, selected.rules());
        policies.assignTemplate(registration, template, acl.id(), policyHash(registration, template, acl.hash()));
        graph.refreshPaths(List.of(registration.resourceId()));
    }

    @Override
    public boolean recalculate(ResourcePolicyRegistration request) {
        var current = policies.lockTemplatePolicy(request.organizationId(), request.resourceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        if (!"TEMPLATE".equals(current.origin()) || current.templateId() == null) {
            return false;
        }
        var registration = new ResourcePolicyRegistration(request.organizationId(), request.actorId(),
                request.resourceId(), current.resourceType(), current.department(), current.classification(), null,
                request.receivedDepartmentId(), request.primaryDepartmentId());
        var template = dao.templateById(registration.organizationId(), current.templateId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        var rules = dao.rules(registration, template.id());
        if (rules.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        validateRules(registration, rules);
        var acl = writeAcl(registration, rules);
        if (acl.id().equals(current.acl())) {
            return false;
        }
        policies.replaceAcl(registration, acl.id(), policyHash(registration, template, acl.hash()));
        audit.record(AuditEvent.allow(registration.organizationId(), registration.actorId(), "POLICY_RECALCULATED",
                registration.resourceType(), registration.resourceId()).reason("RELATION_CHANGED"));
        graph.refreshPaths(List.of(registration.resourceId()));
        return true;
    }

    @Override
    public void rehome(ResourcePolicyRegistration request) {
        requireDepartment(request);
        var current = policies.lockTemplatePolicy(request.organizationId(), request.resourceId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        if (!"TEMPLATE".equals(current.origin())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var registration = new ResourcePolicyRegistration(request.organizationId(), request.actorId(),
                request.resourceId(), current.resourceType(), request.departmentId(),
                request.classification() == null ? current.classification() : request.classification(), null,
                request.receivedDepartmentId(), request.primaryDepartmentId());
        var selected = selectTemplate(registration);
        var acl = writeAcl(registration, selected.rules());
        policies.moveTemplate(registration, selected.template(), acl.id(), policyHash(registration, selected.template(), acl.hash()));
        audit.record(AuditEvent.allow(registration.organizationId(), registration.actorId(), "POLICY_REHOMED",
                registration.resourceType(), registration.resourceId()).reason("OWNER_DEPARTMENT_CHANGED"));
        graph.refreshPaths(List.of(registration.resourceId()));
    }

    private Acl writeAcl(ResourcePolicyRegistration registration, List<PolicyRegistrationRule> rules) {
        var canonical = rules.stream().map(rule -> "[\"" + rule.principal() + "\",\"" + rule.action() + "\",\""
                + rule.effect() + "\"]").collect(Collectors.joining(",", "[", "]"));
        var hash = CommandRules.digest("ACL-v1", canonical);
        var acl = aclRules.store(registration.organizationId(), registration.actorId(), canonical, hash);
        rules.forEach(rule -> aclRules.addRule(acl, rule.principal(), rule.action(), rule.effect(),
                registration.actorId()));
        return new Acl(acl, hash);
    }

    private byte[] policyHash(ResourcePolicyRegistration registration, PolicyRegistrationTemplate template, byte[] acl) {
        return CommandRules.digest(acl, template.id(), template.revision(), registration.departmentId(),
                registration.classification(), registration.receivedDepartmentId(), registration.primaryDepartmentId());
    }

    private record Acl(java.util.UUID id, byte[] hash) {
    }

    @Override
    public RegistrationPolicyPreview preview(ResourcePolicyRegistration registration) {
        requireDepartment(registration);
        if (registration.parentId() != null) {
            var parent = dao.inheritedPolicy(registration)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT));
            return new RegistrationPolicyPreview("INHERITED", parent.name(), parent.classification(),
                    parent.sharing(), summarize(dao.currentRules(parent.acl())));
        }
        var selected = selectTemplate(registration);
        var template = selected.template();
        return new RegistrationPolicyPreview("TEMPLATE", template.name(), registration.classification(),
                template.sharing(), summarize(selected.rules()));
    }

    private void requireDepartment(ResourcePolicyRegistration registration) {
        if (registration.departmentId() == null
                || !dao.activeDepartment(registration.organizationId(), registration.departmentId())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
    }

    private SelectedTemplate selectTemplate(ResourcePolicyRegistration registration) {
        var level = registration.classification();
        if (level == null || level < 0 || level > 3) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var template = dao.template(registration).orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
        var rules = dao.rules(registration, template.id());
        if (rules.isEmpty() || !"NOT_APPLICABLE".equals(template.customerMode())
                || !"NOT_APPLICABLE".equals(template.projectMode())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        validateRules(registration, rules);
        return new SelectedTemplate(template, rules);
    }

    private List<RegistrationPolicyPreview.RuleSummary> summarize(List<PolicyRegistrationRule> rules) {
        return rules.stream().map(rule -> new RegistrationPolicyPreview.RuleSummary(rule.action(), rule.effect()))
                .distinct().toList();
    }

    private record SelectedTemplate(PolicyRegistrationTemplate template, List<PolicyRegistrationRule> rules) {
    }

    private void validateRules(ResourcePolicyRegistration registration, List<PolicyRegistrationRule> rules) {
        if (rules.stream().anyMatch(rule -> "DENY".equals(rule.effect()))
                && !dao.denyEnabled(registration.organizationId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if ("DOCUMENT".equals(registration.resourceType()) || "FOLDER".equals(registration.resourceType())) {
            var department = dao.departmentPrincipal(registration.organizationId(), registration.departmentId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
            var departmentRules = rules.stream().filter(rule -> department.equals(rule.principal())).toList();
            boolean canRead = departmentRules.stream().anyMatch(rule ->
                    "ALLOW".equals(rule.effect()) && "READ".equals(rule.action()));
            boolean explicitlyDenied = departmentRules.stream().anyMatch(rule ->
                    "DENY".equals(rule.effect()) && ("READ".equals(rule.action()) || "SEARCH".equals(rule.action())));
            if (!canRead || explicitlyDenied) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
        }
    }
}
