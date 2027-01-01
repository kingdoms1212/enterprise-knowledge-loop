// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S069] 2026-12-26 모델 호출(임베딩·형태소·재정렬·생성) 동안 DB 트랜잭션이 열려 있지 않은지 확인
// [S074] 2026-12-28 질의 횟수 제한: 버킷이 비면 DB·모델에 닿기 전에 429
// [S090] 2026-12-30 시작 단계가 질문 확인(open)과 시작(start)으로 나뉘어도 모델 호출 동안 트랜잭션이 없음을 확인
// [S099] 2027-01-01 업무 예외 타입으로 확인
// [S108] 2027-01-01 순서는 flow(DocumentQueryFlow), 단계는 실제 DocumentQueryServiceImpl에 선언적 트랜잭션 프록시를 씌워 확인
package com.ekl.core.retrieval.flow;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.SearchFilter;
import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Probe;
import com.ekl.core.retrieval.DocumentQuery.Ranked;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.core.retrieval.DocumentQueryState;
import com.ekl.core.retrieval.blo.DocumentQueryBlo;
import com.ekl.core.retrieval.service.DocumentQueryService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The flow of one question against the real DocumentQueryServiceImpl behind a transaction proxy (no database): every
 * database phase runs in a transaction, every model call with none.
 */
class QueryTransactionsTest {
    private static final SessionContext SESSION = new SessionContext(UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID(), "E", "N", UUID.randomUUID(), 1);
    /** The session at the Service entrance, without Redis. */
    private static final com.ekl.framework.session.CurrentSession SESSIONS =
            new com.ekl.framework.session.CurrentSession() {
                @Override
                public SessionContext current(String sessionId, UUID accountId) {
                    return SESSION;
                }

                @Override
                public SessionContext current(RequestActor actor) {
                    return SESSION;
                }
            };
    private static final com.ekl.common.support.blo.CommandBlo COMMANDS = (com.ekl.common.support.blo.CommandBlo)
            java.lang.reflect.Proxy.newProxyInstance(QueryTransactionsTest.class.getClassLoader(),
                    new Class<?>[]{com.ekl.common.support.blo.CommandBlo.class}, (proxy, method, args) -> null);
    private static final com.ekl.framework.ratelimit.RateLimiter ALLOW =
            key -> com.ekl.framework.ratelimit.RateLimiter.Decision.ALLOWED;

    @Test
    void anEmptyBucketAnswers429BeforeAnyTransaction() {
        var blo = new Recording(0);
        var flow = flow(blo, key -> new com.ekl.framework.ratelimit.RateLimiter.Decision(false, 7));
        com.ekl.framework.ratelimit.RateLimitedException failure = null;
        try {
            flow.query(new RequestActor("s", UUID.randomUUID()), new Request("q", 3, null));
        } catch (com.ekl.framework.ratelimit.RateLimitedException limited) {
            failure = limited;
        }
        assertThat(failure).isNotNull();
        assertThat(failure.status()).isEqualTo(429);
        assertThat(failure.headers().get("Retry-After")).isEqualTo("7");
        assertThat(failure.properties()).containsEntry("code", "QUERY_RATE_LIMITED");
        assertThat(blo.calls).isEmpty();
    }

    @Test
    void everyModelCallRunsWithNoTransactionAndAPolicyMoveSearchesOnceMore() {
        var blo = new Recording(1);
        flow(blo, ALLOW).query(new RequestActor("s", UUID.randomUUID()), new Request("q", 3, null));
        assertThat(blo.calls).containsExactly(
                "open:tx", "start:tx", "understand:-", "retrieve:tx", "rerank:-", "select(retry):tx",
                "retrieve:tx", "rerank:-", "select(last):tx", "generate:-", "finish:tx");
    }

    @Test
    void aSecondMoveDoesNotLoopAgain() {
        var blo = new Recording(5);
        flow(blo, ALLOW).query(new RequestActor("s", UUID.randomUUID()), new Request("q", 3, null));
        assertThat(blo.calls.stream().filter(call -> call.startsWith("select"))).hasSize(2);
    }

    /** The real Service (package-private, so built by reflection as Spring builds it) behind a transaction proxy. */
    private static DocumentQueryFlow flow(Recording blo, com.ekl.framework.ratelimit.RateLimiter limit) {
        try {
            var type = Class.forName("com.ekl.core.retrieval.service.DocumentQueryServiceImpl");
            var service = BeanUtils.instantiateClass(type.getDeclaredConstructors()[0], blo, SESSIONS, COMMANDS);
            var proxy = new ProxyFactory(service);
            proxy.addInterface(DocumentQueryService.class);
            proxy.addAdvice(new TransactionInterceptor(new Transactions(), new AnnotationTransactionAttributeSource()));
            return new DocumentQueryFlowImpl((DocumentQueryService) proxy.getProxy(), blo.models(), limit);
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static void call(List<String> calls, String name) {
        calls.add(name + (TransactionSynchronizationManager.isActualTransactionActive() ? ":tx" : ":-"));
    }

    /** Records each phase and whether a transaction was open; select reports a policy move the first n times. */
    private static final class Recording implements DocumentQueryBlo {
        final List<String> calls = new ArrayList<>();
        int moves;

        Recording(int moves) {
            this.moves = moves;
        }

        private void call(String name) {
            QueryTransactionsTest.call(calls, name);
        }

        /** The model steps, recorded in the same list. */
        QueryModels models() {
            return new QueryModels() {
                @Override
                public String vector(Pipeline pipeline, String question) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void understand(DocumentQueryState state) {
                    call("understand");
                }

                @Override
                public void rerank(DocumentQueryState state) {
                    call("rerank");
                }

                @Override
                public Generation generate(Prepared prepared) {
                    call("generate");
                    return null;
                }

                @Override
                public String keywords(Pipeline pipeline, String question) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public List<Hit> modelRerank(String model, String question, List<Hit> candidates, int limit, Trace trace) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @Override
        public DocumentQueryState open(Request request) {
            call("open");
            return new DocumentQueryState();
        }

        @Override
        public void start(DocumentQueryState state, SessionContext session) {
            call("start");
        }

        @Override
        public void retrieve(DocumentQueryState state, com.ekl.framework.session.SessionCheck recheck) {
            call("retrieve");
        }

        @Override
        public Prepared select(DocumentQueryState state, boolean retry, com.ekl.framework.session.SessionCheck recheck) {
            call(retry ? "select(retry)" : "select(last)");
            if (retry && moves-- > 0) return null;
            return new Prepared(UUID.randomUUID(), 0, new SessionContext(UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID(), "E", "N", UUID.randomUUID(), 1), null, null, "q", List.of(), java.util.Map.of(),
                    null, false, false, new Trace(), null);
        }

        @Override
        public Response finish(Prepared prepared, Generation generation, com.ekl.framework.session.SessionCheck recheck) {
            call("finish");
            return null;
        }

        @Override
        public Prepared probePrepared(Pipeline pipeline, String question, List<Hit> hits) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Probe probeResult(Prepared prepared, Generation generated) {
            throw new UnsupportedOperationException();
        }

        @Override
        public SearchFilter evaluationFilter(SessionContext subject) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Hit> searchForEvaluation(SearchFilter filter, Pipeline pipeline, String vector, String keywords) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Ranked rankForEvaluation(SearchFilter filter, Pipeline pipeline, String question, int topK, String vector,
                                        String keywords, List<Hit> retrieved, List<Hit> reranked) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<com.ekl.core.retrieval.DocumentQuery.Found> found(DocumentQueryState state, com.ekl.framework.session.SessionCheck recheck) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<com.ekl.core.retrieval.DocumentQuery.Found> related(SessionContext session, java.util.UUID resource,
                                                                        String title, int limit,
                                                                        com.ekl.framework.session.SessionCheck recheck) {
            throw new UnsupportedOperationException();
        }
    }

    /** A transaction manager with no database: only the "transaction active" mark that real ones set. */
    private static final class Transactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
