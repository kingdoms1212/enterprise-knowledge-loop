// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S019] 2026-11-29 조직 승계 시 폐지 부서 규칙을 승계 부서로 이관
// [S060] 2026-12-09 조직 승계가 acl DAO를 직접 부르던 부분을 acl 모듈 안으로 옮김 (모듈 경계)
package com.ekl.common.acl.blo;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;
import com.ekl.common.acl.dao.AclDao;
import com.ekl.common.acl.dao.AclRuleDao;
import com.ekl.common.acl.dao.PolicyChangeQueryDao;
import com.ekl.common.acl.port.IndexPolicyPort;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.framework.session.SessionContext;
import org.springframework.stereotype.Component;

@Component
class AccessHandOverBloImpl implements AccessHandOverBlo {
    private static final Comparator<PolicyChange.Rule> ORDER = Comparator.comparing(PolicyChange.Rule::principalId)
            .thenComparing(PolicyChange.Rule::action)
            .thenComparing(PolicyChange.Rule::effect)
            .thenComparing(PolicyChange.Rule::validFrom)
            .thenComparing(PolicyChange.Rule::expiresAt, Comparator.nullsLast(Comparator.naturalOrder()));

    private final PolicyChangeQueryDao policy;
    private final AclDao policies;
    private final AclRuleDao aclRules;
    private final IndexPolicyPort index;
    private final AuditDao audit;
    private final PolicyGraphDao graph;
    private final NoReaderBlo noReaders;

    AccessHandOverBloImpl(PolicyChangeQueryDao policy, AclDao policies, AclRuleDao aclRules, IndexPolicyPort index,
                          AuditDao audit, PolicyGraphDao graph, NoReaderBlo noReaders) {
        this.policy = policy;
        this.policies = policies;
        this.aclRules = aclRules;
        this.index = index;
        this.audit = audit;
        this.graph = graph;
        this.noReaders = noReaders;
    }

    @Override
    public Optional<UUID> person(UUID organization, UUID account) {
        return policy.person(organization, account);
    }

    @Override
    public boolean authorIsPerson(UUID author, UUID person) {
        return policy.authorIsPerson(author, person);
    }

    /**
     * Design 7.8.3: rules that named the abolished department now name the successor, so transferred material keeps
     * a reader once the abolished department's assignments end. The approvals of the calling command cover the
     * change; rules for other principals are kept as they are.
     */
    @Override
    public void handOver(SessionContext session, UUID event, UUID from, UUID to, List<UUID> transferred) {
        if (from != null) {
            for (var id : transferred) {
                var resource = policy.find(session.organizationId(), id).orElse(null);
                if (resource == null) continue;
                var rules = policy.rules(resource.acl());
                if (rules.stream().noneMatch(rule -> from.equals(rule.principalId()))) continue;
                var replaced = rules.stream().map(rule -> from.equals(rule.principalId())
                        ? new PolicyChange.Rule(to, rule.action(), rule.effect(), rule.validFrom(), rule.expiresAt())
                        : rule).distinct().sorted(ORDER).toList();
                var acl = aclRules.writeAcl(session, replaced);
                policies.updatePolicy(resource.id(), acl, resource.parent(), resource.origin(), resource.inherit(),
                        resource.directAcl(),
                        "OVERRIDE".equals(resource.origin()) ? "Department succession: access handed to successor" : null);
            }
        }
        if (!transferred.isEmpty()) {
            index.syncPolicies(session.organizationId(), transferred);
            graph.refreshPaths(transferred);
        }
        noReaders.check(session.organizationId(), transferred, "ORG_CHANGE", event);
    }

    @Override
    public void audit(SessionContext session, UUID resource, String type, String action, String reason) {
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), action, type, resource)
                .reason(reason));
    }
}
