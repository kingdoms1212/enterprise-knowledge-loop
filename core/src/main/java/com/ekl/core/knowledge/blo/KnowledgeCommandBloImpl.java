// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
package com.ekl.core.knowledge.blo;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.service.PolicyGraphService;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.audit.ResourceAccessAudit;
import com.ekl.core.audit.service.AuditService;
import com.ekl.core.distribution.service.DistributionCommandService;
import com.ekl.core.knowledge.KnowledgeDraftEdit;
import com.ekl.core.knowledge.KnowledgeRetirement;
import com.ekl.core.knowledge.dao.KnowledgeCommandDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class KnowledgeCommandBloImpl implements KnowledgeCommandBlo {
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final DistributionCommandService distributions;
    private final AuditService audit;
    private final KnowledgeCommandDao dao;
    private final PolicyGraphService graph;
    private final com.ekl.core.knowledge.dao.KnowledgeDraftDao drafts;

    KnowledgeCommandBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                            DistributionCommandService distributions, AuditService audit, KnowledgeCommandDao dao, com.ekl.core.knowledge.dao.KnowledgeDraftDao drafts,
                            PolicyGraphService graph) {
        this.graph = graph;
        this.drafts = drafts;
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.distributions = distributions;
        this.audit = audit;
        this.dao = dao;
    }

    @Override
    public CommandResult editDraft(RequestActor actor, UUID id, UUID version, KnowledgeDraftEdit input) {
        var session = login.current(actor);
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
        dao.editDraft(version, row.revision(), actor.accountId(), body,
                LocalBlobStore.sha256(body.getBytes(StandardCharsets.UTF_8)));
        return new CommandResult(version, null, row.revision() + 1);
    }

    @Override
    public CommandResult addSource(RequestActor actor, UUID id, UUID version,
                                   com.ekl.core.knowledge.KnowledgeSourceChange input) {
        var session = login.current(actor);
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
        graph.dependenciesChanged(List.of(version));
        dao.touch(version, row.revision());
        return new CommandResult(version, null, row.revision() + 1);
    }

    @Override
    public CommandResult removeSource(RequestActor actor, UUID id, UUID version, UUID source, Long expectedVersion) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var row = lockedDraft(session, id, version, expectedVersion);
        if (!dao.removeRelatedSource(version, source)) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        graph.dependenciesChanged(List.of(version));
        dao.touch(version, row.revision());
        return new CommandResult(version, null, row.revision() + 1);
    }

    private KnowledgeCommandDao.LockedVersion lockedDraft(com.ekl.framework.session.SessionContext session, UUID id, UUID version,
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
    public CommandResult retire(RequestActor actor, UUID id, UUID version, KnowledgeRetirement input) {
        var session = login.current(actor);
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
        commands.enqueue("KNOWLEDGE_VERSION", version, newRevision, "IndexRetire", actor.accountId(), version);
        audit.recordAccess(new ResourceAccessAudit(session, grant.personId(), version, "KNOWLEDGE_VERSION",
                "RETIRE", true, "RETIRED", grant.scope().policyRevision()));
        return new CommandResult(version, null, newRevision);
    }
}
