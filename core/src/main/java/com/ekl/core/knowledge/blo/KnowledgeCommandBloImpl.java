// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
package com.ekl.core.knowledge.blo;

import com.ekl.core.knowledge.LockedVersion;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.blo.PolicyGraphBlo;
import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.audit.ResourceAccessAudit;
import com.ekl.common.audit.blo.AuditBlo;
import com.ekl.core.distribution.blo.DistributionCommandBlo;
import com.ekl.core.knowledge.KnowledgeDraftEdit;
import com.ekl.core.knowledge.KnowledgeRetirement;
import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.framework.util.Hashes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class KnowledgeCommandBloImpl implements KnowledgeCommandBlo {
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final DistributionCommandBlo distributions;
    private final AuditBlo audit;
    private final KnowledgeDao dao;
    private final PolicyGraphBlo graph;
    private final PolicyGraphDao dependencies;
    private final com.ekl.core.knowledge.dao.KnowledgeDraftDao drafts;

    KnowledgeCommandBloImpl(AuthorizationBlo auth, CommandBlo commands,
                            DistributionCommandBlo distributions, AuditBlo audit, KnowledgeDao dao, com.ekl.core.knowledge.dao.KnowledgeDraftDao drafts,
                            PolicyGraphBlo graph, PolicyGraphDao dependencies) {
        this.graph = graph;
        this.dependencies = dependencies;
        this.drafts = drafts;
        this.auth = auth;
        this.commands = commands;
        this.distributions = distributions;
        this.audit = audit;
        this.dao = dao;
    }

    @Override
    public CommandResult editDraft(SessionContext session, UUID id, UUID version, KnowledgeDraftEdit input) {
        commands.lockWork(session.organizationId());
        var row = dao.lock(session.organizationId(), id, version)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!auth.check(session, version, "KNOWLEDGE_VERSION", "WRITE").allowed()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        CommandRules.requireVersion(row.revision(), input.expectedVersion());
        if (!"DRAFT".equals(row.state()) || (input.acl() != null && !input.acl().equals(row.acl()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        var body = CommandRules.required(input.body(), 100_000);
        dao.editDraft(version, row.revision(), session.accountId(), body,
                Hashes.sha256(body.getBytes(StandardCharsets.UTF_8)));
        return new CommandResult(version, null, row.revision() + 1);
    }

    @Override
    public CommandResult addSource(SessionContext session, UUID id, UUID version,
                                   com.ekl.core.knowledge.KnowledgeSourceChange input) {
        commands.lockWork(session.organizationId());
        var row = lockedDraft(session, id, version, input.expectedVersion());
        if (input.documentVersion() == null) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        var locator = CommandRules.required(input.locator(), 2000);
        var source = new com.ekl.core.knowledge.NewKnowledge.Source("RELATED", input.documentVersion(), null, null, locator);
        var policy = drafts.lockSource(session.organizationId(), source)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var access = auth.checkRead(session, policy.resourceId(), policy.type());
        if (!access.allowed() || access.emergency()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (policy.classification() > dao.classification(version) || dao.hasDocumentSource(version, input.documentVersion())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        dao.addRelatedSource(version, input.documentVersion(), policy.resourceId(), locator);
        dependencies.addDependency(version, policy.resourceId());
        graph.refreshDependencies(List.of(version));
        dao.touch(version, row.revision());
        return new CommandResult(version, null, row.revision() + 1);
    }

    @Override
    public CommandResult removeSource(SessionContext session, UUID id, UUID version, UUID source, Long expectedVersion) {
        commands.lockWork(session.organizationId());
        var row = lockedDraft(session, id, version, expectedVersion);
        var document = dao.removeRelatedSource(version, source)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT));
        dependencies.dropUnusedDocumentDependency(version, document);
        graph.refreshDependencies(List.of(version));
        dao.touch(version, row.revision());
        return new CommandResult(version, null, row.revision() + 1);
    }

    private LockedVersion lockedDraft(com.ekl.framework.session.SessionContext session, UUID id, UUID version,
                                                          Long expectedVersion) {
        var row = dao.lock(session.organizationId(), id, version)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!auth.check(session, version, "KNOWLEDGE_VERSION", "WRITE").allowed()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        CommandRules.requireVersion(row.revision(), expectedVersion);
        if (!"DRAFT".equals(row.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return row;
    }

    @Override
    public CommandResult retire(SessionContext session, UUID id, UUID version, KnowledgeRetirement input) {
        commands.lockOrganization(session.organizationId());
        var row = dao.lock(session.organizationId(), id, version)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var grant = auth.check(session, version, "KNOWLEDGE_VERSION", "RETIRE");
        if (!grant.allowed()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        CommandRules.requireVersion(row.revision(), input.expectedVersion());
        var reason = CommandRules.required(input.reason(), 2000);
        if (!"PUBLISHED".equals(row.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        dao.retire(id, version, row.revision(), reason);
        distributions.withdrawVersion(session, version);
        var newRevision = row.revision() + 1;
        commands.bumpPolicyEpoch(session.organizationId());
        commands.enqueue("KNOWLEDGE_VERSION", version, newRevision, "IndexRetire", session.accountId(), version);
        audit.recordAccess(new ResourceAccessAudit(session, grant.personId(), version, "KNOWLEDGE_VERSION",
                "RETIRE", true, "RETIRED", grant.scope().policyRevision()));
        return new CommandResult(version, null, newRevision);
    }
}
