// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.knowledge.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.blo.PolicyGraphBlo;
import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.acl.blo.PolicyRegistrationBlo;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.KnowledgeRevisionDao;
import org.springframework.stereotype.Component;

/**
 * Design 6.3.1: published knowledge is never edited in place. A revision is a new DRAFT version of the same knowledge
 * that starts from the published body and sources, gets its own policy in the same department and classification,
 * and goes through submission and approval again. The published version stays searchable until the revision is
 * published and indexed.
 */
@Component
class KnowledgeRevisionBloImpl implements KnowledgeRevisionBlo {
    private static final String TYPE = "KNOWLEDGE_VERSION";
    private final AuthorizationBlo auth;
    private final PolicyRegistrationBlo policies;
    private final KnowledgeRevisionDao dao;
    private final KnowledgeDao knowledge;
    private final PolicyGraphDao dependencies;
    private final AuditDao audit;
    private final PolicyGraphBlo graph;

    KnowledgeRevisionBloImpl(AuthorizationBlo auth, PolicyRegistrationBlo policies, KnowledgeRevisionDao dao,
                             KnowledgeDao knowledge, PolicyGraphDao dependencies, AuditDao audit, PolicyGraphBlo graph) {
        this.graph = graph;
        this.knowledge = knowledge;
        this.dependencies = dependencies;
        this.audit = audit;
        this.auth = auth;
        this.policies = policies;
        this.dao = dao;
    }

    @Override
    public NewKnowledge.Created revise(SessionContext session, UUID knowledge, UUID version) {
        var published = this.knowledge.lockActivePublished(session.organizationId(), knowledge, version)
                .orElseThrow(() -> new NotFoundException());
        var read = auth.checkRead(session, version, TYPE);
        if (!read.allowed() || read.emergency()) throw new NotFoundException();
        if (!mayRevise(session, version, published.department())) throw new ForbiddenException();
        var open = dao.openVersion(knowledge);
        if (open.isPresent()) return new NewKnowledge.Created(knowledge, open.get());
        var revision = UUID.randomUUID();
        policies.register(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), revision,
                TYPE, published.department(), published.classification(), null));
        this.knowledge.insertRevision(knowledge, published.id(), revision, session.accountId());
        dependencies.copyDependencies(published.id(), revision);
        graph.refreshDependencies(List.of(revision));
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), "KNOWLEDGE_REVISED",
                "KNOWLEDGE_VERSION", revision).reason("REVISION_DRAFT").after("revised_from", published.id()));
        return new NewKnowledge.Created(knowledge, revision);
    }

    @Override
    public boolean mayRevise(SessionContext session, UUID version, UUID department) {
        return department != null && auth.hasRole(session, "CREATE", department)
                && auth.check(session, version, TYPE, "WRITE").allowed();
    }
}
