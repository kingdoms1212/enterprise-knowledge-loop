// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S069] 2026-12-26 짧은 트랜잭션 질의 단계: 권한 판 번호가 바뀌면 다시 검색, 권한이 빠지면 차단
package com.ekl.core.retrieval.blo;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import com.ekl.common.acl.ResourceSearchScope;
import com.ekl.common.acl.SearchFilter;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.retrieval.DevelopmentEmbedding;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.EmbeddingModel;
import com.ekl.core.retrieval.TextEmbedding;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The phases of one question without a database: the policy epoch and the per-hit permission come from stubs, so a
 * change "while a model was answering" is a change between two phase calls.
 */
class QueryPhasesTest {
    private static final UUID ORG = UUID.randomUUID();
    private static final SessionContext SESSION = new SessionContext(ORG, UUID.randomUUID(), UUID.randomUUID(), "E1",
            "Tester", UUID.randomUUID(), 1);
    private static final RequestActor ACTOR = new RequestActor("session", SESSION.accountId(), SESSION);
    private static final EmbeddingModel LOCAL = new EmbeddingModel(UUID.randomUUID(), "dev", DevelopmentEmbedding.RUNTIME, 16);
    private static final UUID ACL = UUID.randomUUID();
    private static final Hit HIT = new Hit(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "DOCUMENT",
            UUID.randomUUID(), ACL, 3, 1, "결제 오류 대응", null, 1, "결제 오류 대응 절차", 1f, true, 1, 1, null, null, null);
    private static final Request QUESTION = new Request("결제 오류 대응", 3, null);

    /** Policy epoch per dao.pipeline call, in order; the last value repeats. */
    private long[] epochs = {1};
    private EmbeddingModel[] models = {LOCAL};
    private final AtomicInteger pipelineReads = new AtomicInteger();
    private Function<Integer, Boolean> permitted = check -> true;
    private final AtomicInteger permissionChecks = new AtomicInteger();

    @Test
    void anEpochMoveBetweenSearchAndSelectionAsksForOneMoreSearch() {
        epochs = new long[]{1, 1, 2};
        var blo = blo();
        var flow = blo.start(ACTOR, QUESTION);
        blo.understand(flow);
        blo.retrieve(ACTOR, flow);
        blo.rerank(flow);
        assertThat(blo.select(ACTOR, flow, true)).as("candidates filtered with old permissions").isNull();

        blo.retrieve(ACTOR, flow);
        blo.rerank(flow);
        var prepared = blo.select(ACTOR, flow, true);
        assertThat(prepared.early()).isNull();
        assertThat(prepared.sent()).containsOnlyKeys("s1");
        assertThat(prepared.pipeline().epoch()).isEqualTo(2);
    }

    @Test
    void withoutRetryTheHitCheckDecidesAlone() {
        epochs = new long[]{1, 1, 2};
        var blo = blo();
        var flow = blo.start(ACTOR, QUESTION);
        blo.understand(flow);
        blo.retrieve(ACTOR, flow);
        var prepared = blo.select(ACTOR, flow, false);
        assertThat(prepared.early()).isNull();
        assertThat(prepared.sent()).hasSize(1);
    }

    @Test
    void aPermissionRemovedWhileTheRerankerRanStopsTheAnswer() {
        // check 1 is before the reranker (retrieve), check 2 before the answer model (select)
        permitted = check -> check == 1;
        var blo = blo();
        var flow = blo.start(ACTOR, QUESTION);
        blo.understand(flow);
        blo.retrieve(ACTOR, flow);
        blo.rerank(flow);
        var prepared = blo.select(ACTOR, flow, true);
        assertThat(prepared.early().status()).isEqualTo("DENIED");
        assertThat(prepared.early().outcomeReason()).isEqualTo("ACL_CHANGED");
        assertThat(prepared.sent()).isEmpty();
    }

    @Test
    void aPermissionRemovedBeforeTheRerankerKeepsTheTextInCore() {
        permitted = check -> false;
        var blo = blo();
        var flow = blo.start(ACTOR, QUESTION);
        blo.understand(flow);
        blo.retrieve(ACTOR, flow);
        blo.rerank(flow);
        var prepared = blo.select(ACTOR, flow, true);
        assertThat(prepared.early().outcomeReason()).isEqualTo("ACL_CHANGED");
        assertThat(permissionChecks).as("select does not check again once retrieve stopped").hasValue(1);
    }

    @Test
    void anotherPipelineActivatedAfterEmbeddingSearchesKeywordsOnly() {
        var other = new EmbeddingModel(UUID.randomUUID(), "dev2", DevelopmentEmbedding.RUNTIME, 32);
        models = new EmbeddingModel[]{LOCAL, other};
        var blo = blo();
        var flow = blo.start(ACTOR, QUESTION);
        blo.understand(flow);
        assertThat(flow.vector).isNotNull();
        blo.retrieve(ACTOR, flow);
        assertThat(flow.vector).as("an old vector cannot search the new index").isNull();
        blo.rerank(flow);
        var prepared = blo.select(ACTOR, flow, true);
        assertThat(prepared.config()).isEqualTo("FTS");
        assertThat(prepared.degraded()).isTrue();
    }

    private DocumentQueryBloImpl blo() {
        LoginService login = stub(LoginService.class, (name, args) -> name.equals("current") ? SESSION : null);
        AuthorizationService authorization = stub(AuthorizationService.class, (name, args) -> switch (name) {
            case "searchFilter" -> new SearchFilter(ORG, Set.of(ACL), Set.of(ACL), Set.of(), Map.of(), Map.of(), 0,
                    Set.of(), 1);
            // asked once per source type; the hit is a DOCUMENT, so that call counts as one permission check
            case "searchableScopes" -> "DOCUMENT".equals(args[2]) && permitted.apply(permissionChecks.incrementAndGet())
                    ? List.of(new ResourceSearchScope(ORG, HIT.resource(), ACL, HIT.policyRevision())) : List.of();
            default -> null;
        });
        CommandService commands = stub(CommandService.class, (name, args) -> null);
        DocumentQueryDao dao = stub(DocumentQueryDao.class, (name, args) -> switch (name) {
            case "pipeline" -> {
                int read = pipelineReads.getAndIncrement();
                yield Optional.of(new Pipeline(PIPELINE, epochs[Math.min(read, epochs.length - 1)],
                        models[Math.min(read, models.length - 1)], null, null, null));
            }
            case "search" -> List.of(HIT);
            case "eligible" -> List.of(HIT.resource());
            case "isCurrent" -> true;
            default -> null;
        });
        ObjectProvider<?> none = stub(ObjectProvider.class, (name, args) -> null);
        @SuppressWarnings("unchecked")
        var blo = new DocumentQueryBloImpl(login, authorization, dao, commands, (ObjectProvider) none,
                (ObjectProvider) none, embedding((ObjectProvider) none), -1, false, false, false, "", new com.ekl.framework.cluster.LocalCluster(),
                org.springframework.boot.context.properties.bind.Binder.get(new org.springframework.core.env.StandardEnvironment())
                        .bindOrCreate("ekl.cluster", com.ekl.framework.cluster.ClusterSettings.class));
        return blo;
    }

    private static final UUID PIPELINE = UUID.randomUUID();

    private static TextEmbedding embedding(ObjectProvider<com.ekl.core.ai.RetrievalModelPort> models) {
        try {
            var constructor = TextEmbedding.class.getDeclaredConstructor(ObjectProvider.class);
            constructor.setAccessible(true);
            return constructor.newInstance(models);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    interface Answer {
        Object of(String method, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, Answer answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> type.getSimpleName();
                };
            }
            var value = answer.of(method.getName(), args == null ? new Object[0] : args);
            if (value == null && method.getReturnType() == boolean.class) return false;
            return value;
        });
    }

    @Test
    void aGraphSourceStartsWithTheWalkThatBroughtItOnlyWhenAsked() {
        var path = new com.ekl.core.retrieval.DocumentQuery.GraphPath(UUID.randomUUID(), "결제 오류 기록", UUID.randomUUID(),
                "결제 화면 E7731", List.of(UUID.randomUUID(), UUID.randomUUID()), List.of("CAUSED_BY", "RESOLVED_BY"),
                UUID.randomUUID(), "PG 인증서 만료");
        var graphHit = new Hit(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "DOCUMENT", UUID.randomUUID(),
                UUID.randomUUID(), 1, 1, "PG 인증서 만료 조치", null, null, "키 보관소에서 새 인증서를 받는다.", 1f, true,
                null, null, 1, null, path);
        assertThat(DocumentQueryBloImpl.contextText(graphHit, true)).isEqualTo(
                "연결: '결제 오류 기록'에 나온 결제 화면 E7731 → 원인 → 조치 → PG 인증서 만료 (이 자료는 그 연결로 찾은 자료)\n"
                        + "키 보관소에서 새 인증서를 받는다.");
        assertThat(DocumentQueryBloImpl.contextText(graphHit, false)).isEqualTo("키 보관소에서 새 인증서를 받는다.");
    }
}
