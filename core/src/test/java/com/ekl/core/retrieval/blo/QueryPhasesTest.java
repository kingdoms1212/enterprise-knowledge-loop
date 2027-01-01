// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S069] 2026-12-26 짧은 트랜잭션 질의 단계: 권한 판 번호가 바뀌면 다시 검색, 권한이 빠지면 차단
// [S083] 2026-12-30 행동을 묻는 질문에 절차 문서 자리 보장(카테고리는 필터가 아니라 우선순위)
// [S090] 2026-12-30 질의 BLO를 단계별 클래스로 나눈 뒤에도 같은 단계 순서로 확인
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
// [S108] 2027-01-01 모델 단계는 flow(QueryModels)로 옮겨 시험에서는 개발용 임베딩과 규칙 키워드로 대신함
package com.ekl.core.retrieval.blo;

import com.ekl.core.retrieval.DocumentQueryState;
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
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.support.blo.CommandBlo;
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
        var state = blo.start(ACTOR, QUESTION);
        blo.understand(state);
        blo.retrieve(ACTOR, state);
        blo.rerank(state);
        assertThat(blo.select(ACTOR, state, true)).as("candidates filtered with old permissions").isNull();

        blo.retrieve(ACTOR, state);
        blo.rerank(state);
        var prepared = blo.select(ACTOR, state, true);
        assertThat(prepared.early()).isNull();
        assertThat(prepared.sent()).containsOnlyKeys("s1");
        assertThat(prepared.pipeline().epoch()).isEqualTo(2);
    }

    @Test
    void withoutRetryTheHitCheckDecidesAlone() {
        epochs = new long[]{1, 1, 2};
        var blo = blo();
        var state = blo.start(ACTOR, QUESTION);
        blo.understand(state);
        blo.retrieve(ACTOR, state);
        var prepared = blo.select(ACTOR, state, false);
        assertThat(prepared.early()).isNull();
        assertThat(prepared.sent()).hasSize(1);
    }

    @Test
    void aPermissionRemovedWhileTheRerankerRanStopsTheAnswer() {
        // check 1 is before the reranker (retrieve), check 2 before the answer model (select)
        permitted = check -> check == 1;
        var blo = blo();
        var state = blo.start(ACTOR, QUESTION);
        blo.understand(state);
        blo.retrieve(ACTOR, state);
        blo.rerank(state);
        var prepared = blo.select(ACTOR, state, true);
        assertThat(prepared.early().status()).isEqualTo("DENIED");
        assertThat(prepared.early().outcomeReason()).isEqualTo("ACL_CHANGED");
        assertThat(prepared.sent()).isEmpty();
    }

    @Test
    void aPermissionRemovedBeforeTheRerankerKeepsTheTextInCore() {
        permitted = check -> false;
        var blo = blo();
        var state = blo.start(ACTOR, QUESTION);
        blo.understand(state);
        blo.retrieve(ACTOR, state);
        blo.rerank(state);
        var prepared = blo.select(ACTOR, state, true);
        assertThat(prepared.early().outcomeReason()).isEqualTo("ACL_CHANGED");
        assertThat(permissionChecks).as("select does not check again once retrieve stopped").hasValue(1);
    }

    @Test
    void anotherPipelineActivatedAfterEmbeddingSearchesKeywordsOnly() {
        var other = new EmbeddingModel(UUID.randomUUID(), "dev2", DevelopmentEmbedding.RUNTIME, 32);
        models = new EmbeddingModel[]{LOCAL, other};
        var blo = blo();
        var state = blo.start(ACTOR, QUESTION);
        blo.understand(state);
        assertThat(state.vector()).isNotNull();
        blo.retrieve(ACTOR, state);
        assertThat(state.vector()).as("an old vector cannot search the new index").isNull();
        blo.rerank(state);
        var prepared = blo.select(ACTOR, state, true);
        assertThat(prepared.config()).isEqualTo("FTS");
        assertThat(prepared.degraded()).isTrue();
    }

    private Q blo() {
        return blo(false, Map.of());
    }

    private Q blo(boolean procedureSlot, Map<UUID, String> categories) {
        return blo(procedureSlot, categories, 0, List.of());
    }

    private Q blo(boolean procedureSlot, Map<UUID, String> categories, int neighborChars,
                                     List<com.ekl.core.retrieval.DocumentNeighbor> neighbors) {
        return blo(procedureSlot, categories, neighborChars, neighbors, false, List.of());
    }

    private Q blo(boolean procedureSlot, Map<UUID, String> categories, int neighborChars,
                                     List<com.ekl.core.retrieval.DocumentNeighbor> neighbors,
                                     boolean slotFromContext, List<Hit> graphNeighbors) {
        AuthorizationBlo authorization = stub(AuthorizationBlo.class, (name, args) -> switch (name) {
            case "searchFilter" -> new SearchFilter(ORG, Set.of(ACL), Set.of(ACL), Set.of(), Map.of(), Map.of(), 0,
                    Set.of(), 1);
            // asked once per source type; the hit is a DOCUMENT, so that call counts as one permission check
            case "searchableScopes" -> "DOCUMENT".equals(args[2]) && permitted.apply(permissionChecks.incrementAndGet())
                    ? List.of(new ResourceSearchScope(ORG, HIT.resource(), ACL, HIT.policyRevision())) : List.of();
            default -> null;
        });
        CommandBlo commands = stub(CommandBlo.class, (name, args) -> null);
        DocumentQueryDao dao = stub(DocumentQueryDao.class, (name, args) -> switch (name) {
            case "pipeline" -> {
                int read = pipelineReads.getAndIncrement();
                yield Optional.of(new Pipeline(PIPELINE, epochs[Math.min(read, epochs.length - 1)],
                        models[Math.min(read, models.length - 1)], null, null, null));
            }
            case "search" -> List.of(HIT);
            case "eligible" -> List.of(HIT.resource());
            case "isCurrent" -> true;
            case "documentCategories" -> categories;
            case "neighbors" -> neighbors;
            case "graphNeighbors" -> graphNeighbors;
            default -> null;
        });
        ObjectProvider<?> none = stub(ObjectProvider.class, (name, args) -> null);
        @SuppressWarnings("unchecked")
        com.ekl.core.retrieval.TextEmbedding embedding = embedding((ObjectProvider) none);
        int graphDepth = slotFromContext ? 1 : -1;
        var checks = new QueryChecksImpl(authorization, dao);
        var candidates = new QueryCandidatesImpl(authorization, dao, commands, checks, graphDepth);
        var selection = new QuerySelectionImpl(dao, commands, checks, graphDepth, slotFromContext, procedureSlot,
                neighborChars, slotFromContext);
        var finish = new QueryFinishImpl(authorization, dao, commands, checks, selection, graphDepth);
        return new Q(new DocumentQueryBloImpl(authorization, dao, candidates, selection, finish), selection, embedding);
    }

    /**
     * The phases as the flow runs them, with the asker's session for every re-check. The model steps between them are
     * what QueryModels does with no rerank or morpheme model: the development embedding and the rule keyword query.
     */
    private record Q(DocumentQueryBloImpl blo, QuerySelection selection, com.ekl.core.retrieval.TextEmbedding embedding) {
        DocumentQueryState start(com.ekl.framework.session.RequestActor actor, Request request) {
            var state = blo.open(request);
            blo.start(state, actor.context());
            return state;
        }

        void understand(DocumentQueryState state) {
            if (state.early() != null) return;
            state.setVector(embedding.query(state.pipeline().model(), state.question()));
            state.setKeywords(com.ekl.core.retrieval.KeywordQuery.of(state.question()));
        }

        void retrieve(com.ekl.framework.session.RequestActor actor, DocumentQueryState state) {
            blo.retrieve(state, actor::context);
        }

        void rerank(DocumentQueryState state) {
            if (state.early() == null) state.setReranked(null);
        }

        com.ekl.core.retrieval.DocumentQuery.Prepared select(com.ekl.framework.session.RequestActor actor,
                                                             DocumentQueryState state, boolean retry) {
            return blo.select(state, retry, actor::context);
        }

        List<Hit> withNeighbors(List<Hit> hits) {
            return selection.withNeighbors(hits);
        }

        List<Hit> graphSlot(boolean pipelineIndex, SearchFilter filter, Pipeline pipeline, String keywords,
                            List<Hit> retrieved, List<Hit> hits) {
            return selection.graphSlot(pipelineIndex, filter, pipeline, keywords, retrieved, hits);
        }

        List<Hit> procedureSlot(String question, List<Hit> retrieved, List<Hit> hits) {
            return selection.procedureSlot(question, retrieved, hits);
        }
    }

    private static final UUID PIPELINE = UUID.randomUUID();

    private static TextEmbedding embedding(ObjectProvider<com.ekl.core.ai.RetrievalModelPort> models) {
        try {
            var constructor = Class.forName("com.ekl.core.retrieval.ModelTextEmbedding").getDeclaredConstructor(ObjectProvider.class);
            constructor.setAccessible(true);
            return (TextEmbedding) constructor.newInstance(models);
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
        assertThat(com.ekl.core.retrieval.QueryRules.contextText(graphHit, true)).isEqualTo(
                "연결: '결제 오류 기록'에 나온 결제 화면 E7731 → 원인 → 조치 → PG 인증서 만료 (이 자료는 그 연결로 찾은 자료)\n"
                        + "키 보관소에서 새 인증서를 받는다.");
        assertThat(com.ekl.core.retrieval.QueryRules.contextText(graphHit, false)).isEqualTo("키 보관소에서 새 인증서를 받는다.");
    }

    private static Hit doc(String title, boolean graph) {
        return new Hit(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "DOCUMENT", UUID.randomUUID(),
                UUID.randomUUID(), 1, 1, title, null, null, title, 1f, true, null, null, graph ? 1 : null, null, null);
    }

    @Test
    void aSourceCarriesItsNeighbourChunksOnlyWhenSet() {
        // [S083] Only the text sent to the model changes; the chunk, source and permission data stay the hit's.
        var last = doc("충전 뒤 원래 업체로 되돌린다.", false);
        var middle = new Hit(UUID.randomUUID(), last.revision(), last.resource(), "DOCUMENT", last.version(), last.acl(), 1, 1,
                last.title(), null, null, "보조 업체로 바꾼다.", 1f, true, null, null, null, null, null);
        var other = doc("다른 문서", false);
        var first = UUID.randomUUID();
        var neighbors = List.of(
                new com.ekl.core.retrieval.DocumentNeighbor(last.chunk(), last.chunk(), 3, 0, last.text()),
                new com.ekl.core.retrieval.DocumentNeighbor(last.chunk(), middle.chunk(), 2, 1, middle.text()),
                new com.ekl.core.retrieval.DocumentNeighbor(last.chunk(), first, 1, 2, "긴급 충전을 요청한다."),
                new com.ekl.core.retrieval.DocumentNeighbor(middle.chunk(), middle.chunk(), 2, 0, middle.text()),
                new com.ekl.core.retrieval.DocumentNeighbor(middle.chunk(), first, 1, 1, "긴급 충전을 요청한다."));
        var expanded = blo(false, Map.of(), 400, neighbors).withNeighbors(List.of(last, middle, other));
        assertThat(expanded).as("two chunks of one revision become one source").hasSize(2);
        assertThat(expanded.get(0).text()).as("in document order, each chunk once")
                .isEqualTo("긴급 충전을 요청한다.\n보조 업체로 바꾼다.\n충전 뒤 원래 업체로 되돌린다.");
        assertThat(expanded.get(0).chunk()).isEqualTo(last.chunk());
        assertThat(expanded.get(0).acl()).isEqualTo(last.acl());
        assertThat(expanded.get(1)).isSameAs(other);
        assertThat(blo(false, Map.of(), 0, neighbors).withNeighbors(List.of(last)).get(0))
                .as("off by default").isSameAs(last);
    }

    private static Hit linked(Hit seed, String title) {
        var path = new com.ekl.core.retrieval.DocumentQuery.GraphPath(seed.revision(), seed.title(), UUID.randomUUID(),
                "원인", List.of(), List.of(), UUID.randomUUID(), "원인");
        return new Hit(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "DOCUMENT", UUID.randomUUID(),
                UUID.randomUUID(), 1, 1, title, null, null, title, 0f, true, null, null, 1, null, path);
    }

    @Test
    void theGraphPlaceFollowsTheBestContextHitThatHasANeighbour() {
        // [S083] The top hit is a look-alike with no linked runbook; the record lower down names the cause.
        var lookAlike = doc("하얀 페이지 표시 브라우저 조치", false);
        var record = doc("급여 명세서 열람 오류 기록", false);
        var other = doc("페이지 접근 권한 요청 조치", false);
        var runbook = linked(record, "PDF 엔진 버전 불일치 조치");
        var notCandidate = linked(lookAlike, "검색 후보가 아닌 조치");
        var retrieved = List.of(lookAlike, record, other, new Hit(UUID.randomUUID(), runbook.revision(), runbook.resource(),
                "DOCUMENT", runbook.version(), runbook.acl(), 1, 1, runbook.title(), null, null, "본문", 0f, true, null, null,
                1, null, null));
        var context = List.of(lookAlike, record, other);
        var on = blo(false, Map.of(), 0, List.of(), true, List.of(notCandidate, runbook));
        assertThat(on.graphSlot(false, null, null, "", retrieved, context))
                .as("only a search candidate, from the best seed that has one").containsExactly(lookAlike, record, runbook);
        assertThat(on.graphSlot(false, null, null, "", retrieved, List.of(lookAlike, other, record)))
                .as("the seed itself keeps its place").containsExactly(lookAlike, runbook, record);
    }

    @Test
    void anActionQuestionGetsAProcedureInTheContextOnlyWhenNoneIsThere() {
        // [S083] Category is a priority: the best procedure candidate takes the lowest place that is not the graph one.
        var record = doc("결제 오류 기록", false);
        var other = doc("결제 화면 안내", false);
        var graphHit = doc("결제 연동 설명", true);
        var procedure = doc("PG 인증서 만료 조치", false);
        var linked = doc("키 교체 조치", true);
        var categories = Map.of(record.version(), "INCIDENT", other.version(), "NOTICE", graphHit.version(), "TECHNICAL",
                procedure.version(), "PROCEDURE", linked.version(), "PROCEDURE");
        var context = List.of(record, other, graphHit);
        var on = blo(true, categories);
        assertThat(on.procedureSlot("결제 오류가 나면 어떻게 하나요?", List.of(record, other, procedure, graphHit), context))
                .containsExactly(record, procedure, graphHit);
        assertThat(on.procedureSlot("결제 오류가 나면 어떻게 하나요?", List.of(record, other, procedure, graphHit, linked),
                context)).as("a procedure the graph tied in comes first").containsExactly(record, linked, graphHit);
        assertThat(on.procedureSlot("결제 오류는 무엇인가요?", List.of(record, other, procedure, graphHit), context))
                .as("not an action question").isEqualTo(context);
        var withProcedure = List.of(record, procedure, graphHit);
        assertThat(on.procedureSlot("어떻게 하나요?", List.of(record, procedure, linked, graphHit), withProcedure))
                .isEqualTo(withProcedure);
        assertThat(blo(false, categories).procedureSlot("어떻게 하나요?", List.of(record, other, procedure, graphHit),
                context)).as("off by default").isEqualTo(context);
    }
}
