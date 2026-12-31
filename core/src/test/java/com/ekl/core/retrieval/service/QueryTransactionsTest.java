// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S069] 2026-12-26 모델 호출(임베딩·형태소·재정렬·생성) 동안 DB 트랜잭션이 열려 있지 않은지 확인
// [S074] 2026-12-28 질의 횟수 제한: 버킷이 비면 DB·모델에 닿기 전에 429
// [S090] 2026-12-30 시작 단계가 질문 확인(open)과 시작(start)으로 나뉘어도 모델 호출 동안 트랜잭션이 없음을 확인
package com.ekl.core.retrieval.service;

import com.ekl.core.retrieval.blo.DocumentQueryFlow;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Probe;
import com.ekl.core.retrieval.DocumentQuery.Ranked;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.core.retrieval.blo.DocumentQueryBlo;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;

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
        var service = new DocumentQueryServiceImpl(blo, SESSIONS, COMMANDS, new Transactions(),
                key -> new com.ekl.framework.ratelimit.RateLimiter.Decision(false, 7));
        com.ekl.framework.ratelimit.RateLimitedException failure = null;
        try {
            service.query(new RequestActor("s", UUID.randomUUID()), new Request("q", 3, null));
        } catch (com.ekl.framework.ratelimit.RateLimitedException limited) {
            failure = limited;
        }
        assertThat(failure).isNotNull();
        assertThat(failure.getStatusCode().value()).isEqualTo(429);
        assertThat(failure.getHeaders().getFirst("Retry-After")).isEqualTo("7");
        assertThat(failure.getBody().getProperties()).containsEntry("code", "QUERY_RATE_LIMITED");
        assertThat(blo.calls).isEmpty();
    }
    @Test
    void everyModelCallRunsWithNoTransactionAndAPolicyMoveSearchesOnceMore() {
        var blo = new Recording(1);
        var service = new DocumentQueryServiceImpl(blo, SESSIONS, COMMANDS, new Transactions(), ALLOW);
        service.query(new RequestActor("s", UUID.randomUUID()), new Request("q", 3, null));
        assertThat(blo.calls).containsExactly(
                "open:tx", "start:tx", "understand:-", "retrieve:tx", "rerank:-", "select(retry):tx",
                "retrieve:tx", "rerank:-", "select(last):tx", "generate:-", "finish:tx");
    }

    @Test
    void aSecondMoveDoesNotLoopAgain() {
        var blo = new Recording(5);
        new DocumentQueryServiceImpl(blo, SESSIONS, COMMANDS, new Transactions(), ALLOW).query(new RequestActor("s", UUID.randomUUID()),
                new Request("q", 3, null));
        assertThat(blo.calls.stream().filter(call -> call.startsWith("select"))).hasSize(2);
    }

    /** Records each phase and whether a transaction was open; select reports a policy move the first n times. */
    private static final class Recording implements DocumentQueryBlo {
        final List<String> calls = new ArrayList<>();
        int moves;

        Recording(int moves) {
            this.moves = moves;
        }

        private void call(String name) {
            calls.add(name + (TransactionSynchronizationManager.isActualTransactionActive() ? ":tx" : ":-"));
        }

        @Override
        public DocumentQueryFlow open(Request request) {
            call("open");
            return new DocumentQueryFlow();
        }

        @Override
        public void start(DocumentQueryFlow flow, SessionContext session) {
            call("start");
        }

        @Override
        public void understand(DocumentQueryFlow flow) {
            call("understand");
        }

        @Override
        public void retrieve(DocumentQueryFlow flow, com.ekl.framework.session.SessionCheck recheck) {
            call("retrieve");
        }

        @Override
        public void rerank(DocumentQueryFlow flow) {
            call("rerank");
        }

        @Override
        public Prepared select(DocumentQueryFlow flow, boolean retry, com.ekl.framework.session.SessionCheck recheck) {
            call(retry ? "select(retry)" : "select(last)");
            if (retry && moves-- > 0) return null;
            return new Prepared(UUID.randomUUID(), 0, new SessionContext(UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID(), "E", "N", UUID.randomUUID(), 1), null, null, "q", List.of(), java.util.Map.of(),
                    null, false, false, new Trace(), null);
        }

        @Override
        public Generation generate(Prepared prepared) {
            call("generate");
            return null;
        }

        @Override
        public Response finish(Prepared prepared, Generation generation, com.ekl.framework.session.SessionCheck recheck) {
            call("finish");
            return null;
        }

        @Override
        public Probe probeGeneration(com.ekl.core.retrieval.DocumentQuery.Pipeline pipeline, String question, List<Hit> hits) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Ranked rankForEvaluation(SessionContext subject, Pipeline pipeline, String question, int topK) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<com.ekl.core.retrieval.DocumentQuery.Found> found(DocumentQueryFlow flow, com.ekl.framework.session.SessionCheck recheck) {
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
