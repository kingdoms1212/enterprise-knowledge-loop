package com.ekl.core.knowledge.blo;

import java.util.List;
import java.util.UUID;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.acl.service.PolicyRegistrationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.CommandResult;
import com.ekl.common.support.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.knowledge.CaseKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.CaseKnowledgeDao;
import com.ekl.core.knowledge.dao.KnowledgeDraftDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class CaseKnowledgeBloImpl implements CaseKnowledgeBlo {
    private final LoginService login;
    private final AuthorizationService authorization;
    private final PolicyRegistrationService policies;
    private final CommandService commands;
    private final CaseKnowledgeDao cases;
    private final KnowledgeDraftDao drafts;

    CaseKnowledgeBloImpl(LoginService login, AuthorizationService authorization, PolicyRegistrationService policies,
                         CommandService commands, CaseKnowledgeDao cases, KnowledgeDraftDao drafts) {
        this.login = login;
        this.authorization = authorization;
        this.policies = policies;
        this.commands = commands;
        this.cases = cases;
        this.drafts = drafts;
    }

    @Override
    public NewKnowledge.Created create(RequestActor actor, UUID id, String key, CaseKnowledge input) {
        var session = login.current(actor);
        commands.lockOrganization(session.organizationId());
        var row = cases.lock(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var access = authorization.checkRead(session, id, "CASE");
        if (!access.allowed() || access.emergency()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!session.accountId().equals(row.handler()) || !authorization.hasRole(session, "CREATE", row.department())
                || !authorization.check(session, id, "CASE", "DECIDE").allowed()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var title = CommandRules.required(input.title(), 255);
        var applicability = input.applicability() == null ? null : CommandRules.required(input.applicability(), 2000);
        var result = commands.once(session, "POST /cases/" + id + "/knowledge-drafts", key,
                CommandRules.digest(title, applicability, input.expectedVersion()), 201, () -> {
                    var existing = cases.draft(id);
                    if (existing.isPresent()) return new CommandResult(existing.get().knowledgeId(), null, 0L);
                    CommandRules.requireVersion(row.revision(), input.expectedVersion());
                    if (!"CLOSED".equals(row.state()) || row.classification() == null || row.decision() == null
                            || (row.outcome() == null && !"NO_REPLY_NEEDED".equals(row.closeType()))) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT);
                    }
                    var scope = row.applicability() == null ? applicability : row.applicability();
                    boolean noAction = "NO_REPLY_NEEDED".equals(row.closeType());
                    if (noAction) scope = CommandRules.required(scope, 2000);
                    var summary = noAction ? row.note() : row.summary();
                    var knowledge = UUID.randomUUID();
                    var version = UUID.randomUUID();
                    var outcome = row.outcome() == null ? cases.outcome(row, scope) : row.outcome();
                    if (noAction) cases.requireApplicability(outcome, scope);
                    var source = new NewKnowledge.Source("PRIMARY", null, id, outcome, "종결 결과");
                    var body = "## 처리 결과\n" + summary + (scope == null ? "" : "\n\n## 적용 조건\n" + scope)
                            + (row.limitations() == null ? "" : "\n\n## 한계\n" + row.limitations());
                    policies.register(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), version,
                            "KNOWLEDGE_VERSION", row.department(), row.classification(), null));
                    drafts.insert(session, knowledge, version, new NewKnowledge(title,
                            noAction ? "REFERENCE" : "FAIL".equals(row.result()) ? "LESSON" : "SOLUTION", body,
                            List.of(source), row.classification(), null, null),
                            com.ekl.common.support.service.LocalBlobStore.sha256(body.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                    drafts.addSource(version, source, new KnowledgeDraftDao.SourcePolicy(id, "CASE", row.department(), row.classification()));
                    cases.register(id, version);
                    cases.requested(id, session.accountId());
                    return new CommandResult(knowledge, null, 0L);
                });
        return new NewKnowledge.Created(result.id(), drafts.initialVersion(result.id()));
    }
}
