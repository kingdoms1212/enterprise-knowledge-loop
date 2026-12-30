// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.knowledge.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.blo.PolicyGraphBlo;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.acl.blo.PolicyRegistrationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.KnowledgeRevisionDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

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
    private final PolicyGraphBlo graph;

    KnowledgeRevisionBloImpl(AuthorizationBlo auth, PolicyRegistrationBlo policies, KnowledgeRevisionDao dao,
                             PolicyGraphBlo graph) {
        this.graph = graph;
        this.auth = auth;
        this.policies = policies;
        this.dao = dao;
    }

    @Override
    public NewKnowledge.Created revise(SessionContext session, UUID knowledge, UUID version) {
        var published = dao.lockActivePublished(session.organizationId(), knowledge, version)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var read = auth.checkRead(session, version, TYPE);
        if (!read.allowed() || read.emergency()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!mayRevise(session, version, published.department())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var open = dao.openVersion(knowledge);
        if (open.isPresent()) return new NewKnowledge.Created(knowledge, open.get());
        var revision = UUID.randomUUID();
        policies.register(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), revision,
                TYPE, published.department(), published.classification(), null));
        dao.insertRevision(knowledge, published.id(), revision, session.accountId());
        graph.refreshDependencies(List.of(revision));
        dao.audit(session.organizationId(), session.accountId(), published.id(), revision);
        return new NewKnowledge.Created(knowledge, revision);
    }

    @Override
    public boolean mayRevise(SessionContext session, UUID version, UUID department) {
        return department != null && auth.hasRole(session, "CREATE", department)
                && auth.check(session, version, TYPE, "WRITE").allowed();
    }
}
