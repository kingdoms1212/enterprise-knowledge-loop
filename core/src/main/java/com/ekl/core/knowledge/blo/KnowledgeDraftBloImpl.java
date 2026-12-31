// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
package com.ekl.core.knowledge.blo;

import com.ekl.core.knowledge.SourcePolicy;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.blo.PolicyGraphBlo;
import com.ekl.common.acl.dao.PolicyGraphDao;
import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.acl.blo.PolicyRegistrationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.KnowledgeDraftDao;
import com.ekl.framework.util.Hashes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class KnowledgeDraftBloImpl implements KnowledgeDraftBlo {
    private static final Set<String> KINDS = Set.of("SOLUTION", "LESSON", "REFERENCE");
    private final AuthorizationBlo auth;
    private final PolicyRegistrationBlo policies;
    private final CommandBlo commands;
    private final KnowledgeDraftDao dao;
    private final KnowledgeDao knowledge;
    private final PolicyGraphDao dependencies;
    private final KnowledgeRevisionBlo revisions;
    private final PolicyGraphBlo graph;

    KnowledgeDraftBloImpl(AuthorizationBlo auth, PolicyRegistrationBlo policies,
                         CommandBlo commands, KnowledgeDraftDao dao, KnowledgeDao knowledge,
                         PolicyGraphDao dependencies, KnowledgeRevisionBlo revisions, PolicyGraphBlo graph) {
        this.graph = graph;
        this.knowledge = knowledge;
        this.dependencies = dependencies;
        this.revisions = revisions;
        this.auth = auth;
        this.policies = policies;
        this.commands = commands;
        this.dao = dao;
    }

    @Override
    public NewKnowledge.Created create(SessionContext session, String key, NewKnowledge input) {
        if (!auth.hasRole(session, "CREATE", null)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var title = CommandRules.required(input.title(), 255);
        var body = CommandRules.required(input.body(), 100_000);
        var kind = input.kind() == null ? "REFERENCE" : input.kind();
        if (!KINDS.contains(kind) || input.sources() == null || input.sources().isEmpty()
                || input.sources().size() > 30) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var sources = normalizeSources(input.sources());
        commands.lockWork(session.organizationId());
        var sourcePolicies = new LinkedHashMap<NewKnowledge.Source, SourcePolicy>();
        var departments = new HashSet<UUID>();
        var highestClassification = 0;
        for (var source : sources) {
            var policy = dao.lockSource(session.organizationId(), source)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            var access = auth.checkRead(session, policy.resourceId(), policy.type());
            if (!access.allowed() || access.emergency()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            sourcePolicies.put(source, policy);
            highestClassification = Math.max(highestClassification, policy.classification());
            if ("PRIMARY".equals(source.role())) {
                departments.add(policy.ownerDepartment());
            }
        }
        if (departments.size() != 1 || departments.contains(null)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var department = departments.iterator().next();
        if (!auth.hasRole(session, "CREATE", department)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var level = input.classification() == null ? highestClassification : input.classification();
        if (level < highestClassification || level > 3) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var sourceHash = CommandRules.digest(sources.stream().map(source -> CommandRules.digest(source.role(),
                source.document(), source.issueId(), source.outcome(), source.locator())).toArray());
        var requestHash = CommandRules.digest(title, kind, body, sourceHash, level, input.acl(), input.sharing());
        var result = commands.once(session, "POST /knowledge", key, requestHash, 201, () -> {
            var knowledge = UUID.randomUUID();
            var version = UUID.randomUUID();
            policies.register(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), version,
                    "KNOWLEDGE_VERSION", department, level, null));
            if (!dao.matchesRequestedPolicy(version, input.acl(), input.sharing())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            var normalized = new NewKnowledge(title, kind, body, sources, level, input.acl(), input.sharing());
            this.knowledge.createDraft(session, knowledge, version, normalized,
                    Hashes.sha256(body.getBytes(StandardCharsets.UTF_8)));
            sourcePolicies.forEach((source, policy) -> {
                this.knowledge.addSource(version, source, policy);
                dependencies.addDependency(version, policy.resourceId());
            });
            graph.refreshDependencies(List.of(version));
            return new CommandResult(knowledge, null, 0L);
        });
        return new NewKnowledge.Created(result.id(), dao.initialVersion(result.id()));
    }

    @Override
    public NewKnowledge.Created revise(SessionContext session, UUID knowledge, UUID version) {
        commands.lockWork(session.organizationId());
        return revisions.revise(session, knowledge, version);
    }

    private List<NewKnowledge.Source> normalizeSources(List<NewKnowledge.Source> sources) {
        var identities = new HashSet<UUID>();
        return sources.stream().map(source -> {
            if (source == null || !("PRIMARY".equals(source.role()) || "RELATED".equals(source.role()))
                    || (source.document() == null && (source.issueId() == null || source.outcome() == null))
                    || (source.document() != null && (source.issueId() != null || source.outcome() != null))
                    || !identities.add(source.document() == null ? source.outcome() : source.document())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            return new NewKnowledge.Source(source.role(), source.document(), source.issueId(), source.outcome(),
                    CommandRules.required(source.locator(), 2000));
        }).toList();
    }
}
