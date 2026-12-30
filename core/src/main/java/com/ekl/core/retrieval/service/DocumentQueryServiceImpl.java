// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S069] 2026-12-26 임베딩·형태소·재정렬 호출도 조직 잠금·DB 트랜잭션 밖으로, 권한 판 번호가 바뀌면 한 번 다시 검색
// [S074] 2026-12-28 사용자별 질의 횟수 제한: DB·모델에 닿기 전에 Redis 토큰 버킷으로
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구: 질의와 같은 단계·횟수 제한, 생성 없이
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
package com.ekl.core.retrieval.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.blo.DocumentQueryBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class DocumentQueryServiceImpl implements DocumentQueryService {
    private final DocumentQueryBlo blo;
    private final TransactionTemplate transaction;
    private final com.ekl.framework.ratelimit.RateLimiter limit;

    DocumentQueryServiceImpl(DocumentQueryBlo blo, PlatformTransactionManager transactions,
                             @org.springframework.beans.factory.annotation.Qualifier("queryLimit")
                             com.ekl.framework.ratelimit.RateLimiter limit) {
        this.blo = blo;
        this.limit = limit;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Four short transactions with every model call between them. Each transaction takes the organization's shared
     * query lock and a connection only for its own SQL; the embedding, morpheme, rerank and answer models (seconds to
     * tens of seconds) run with neither, so concurrent questions no longer use up the connection pool and a permission
     * change no longer waits behind them. Permissions are checked again in the selecting transaction, before any text
     * goes to the answer model, and in the finishing one, before the answer is returned. When the policy epoch moved
     * between search and selection the question is searched once more with the new permissions.
     */
    @Override
    public Response query(RequestActor actor, Request request) {
        // One account's questions are counted across every server before any connection, lock or model is used.
        var decision = limit.take(actor.accountId().toString());
        if (!decision.allowed()) {
            throw new com.ekl.framework.ratelimit.RateLimitedException("QUERY_RATE_LIMITED", decision.retryAfterSeconds());
        }
        var flow = transaction.execute(status -> blo.start(actor, request));
        blo.understand(flow);
        Prepared prepared = null;
        for (int attempt = 1; prepared == null; attempt++) {
            boolean retry = attempt < 2;
            transaction.executeWithoutResult(status -> blo.retrieve(actor, flow));
            blo.rerank(flow);
            prepared = transaction.execute(status -> blo.select(actor, flow, retry));
        }
        var ready = prepared;
        var generated = blo.generate(ready);
        return transaction.execute(status -> blo.finish(actor, ready, generated));
    }

    @Override
    public java.util.List<com.ekl.core.retrieval.DocumentQuery.Found> searchForAssistant(RequestActor actor,
                                                                                         String question, int limit) {
        var decision = this.limit.take(actor.accountId().toString());
        if (!decision.allowed()) {
            throw new com.ekl.framework.ratelimit.RateLimitedException("QUERY_RATE_LIMITED", decision.retryAfterSeconds());
        }
        var flow = transaction.execute(status -> blo.start(actor, new Request(question, limit, null)));
        blo.understand(flow);
        transaction.executeWithoutResult(status -> blo.retrieve(actor, flow));
        blo.rerank(flow);
        return transaction.execute(status -> blo.found(actor, flow));
    }

    @Override
    public java.util.List<com.ekl.core.retrieval.DocumentQuery.Found> relatedForAssistant(RequestActor actor,
                                                                                          java.util.UUID resource,
                                                                                          String title, int limit) {
        var decision = this.limit.take(actor.accountId().toString());
        if (!decision.allowed()) {
            throw new com.ekl.framework.ratelimit.RateLimitedException("QUERY_RATE_LIMITED", decision.retryAfterSeconds());
        }
        return transaction.execute(status -> blo.related(actor, resource, title, limit));
    }
}
