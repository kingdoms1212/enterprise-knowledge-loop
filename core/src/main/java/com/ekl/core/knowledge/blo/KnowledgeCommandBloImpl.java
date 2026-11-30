package com.ekl.core.knowledge.blo;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.CommandResult;
import com.ekl.common.support.CommandRules;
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
    private final com.ekl.core.knowledge.dao.KnowledgeDraftDao drafts;

    KnowledgeCommandBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                            DistributionCommandService distributions, AuditService audit, KnowledgeCommandDao dao, com.ekl.core.knowledge.dao.KnowledgeDraftDao drafts) {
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
        dao.touch(version, row.revision());
        return new CommandResult(version, null, row.revision() + 1);
    }

    @Override
    public CommandResult removeSource(RequestActor actor, UUID id, UUID version, UUID source, Long expectedVersion) {
        var session = login.current(actor);
        commands.lockWork(session.organizationId());
        var row = lockedDraft(session, id, version, expectedVersion);
        if (!dao.removeRelatedSource(version, source)) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        dao.touch(version, row.revision());
        return new CommandResult(version, null, row.revision() + 1);
    }

    private KnowledgeCommandDao.LockedVersion lockedDraft(com.ekl.common.auth.SessionContext session, UUID id, UUID version,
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
