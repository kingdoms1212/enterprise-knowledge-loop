// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S069] 2026-12-26 임베딩·형태소·재정렬 호출도 조직 잠금·DB 트랜잭션 밖으로, 권한 판 번호가 바뀌면 한 번 다시 검색
// [S074] 2026-12-28 사용자별 질의 횟수 제한: DB·모델에 닿기 전에 Redis 토큰 버킷으로
// [S108] 2027-01-01 Service의 TransactionTemplate 흐름을 flow로: 단계는 Service, 모델은 QueryModels
package com.ekl.core.retrieval.flow;

import java.util.List;

import com.ekl.core.retrieval.DocumentQuery.Found;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.service.DocumentQueryService;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.ratelimit.RateLimitedException;
import com.ekl.framework.ratelimit.RateLimiter;
import com.ekl.framework.session.RequestActor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
class DocumentQueryFlowImpl implements DocumentQueryFlow {
    private final DocumentQueryService phases;
    private final QueryModels models;
    private final RateLimiter limit;

    DocumentQueryFlowImpl(DocumentQueryService phases, QueryModels models, @Qualifier("queryLimit") RateLimiter limit) {
        this.phases = phases;
        this.models = models;
        this.limit = limit;
    }

    @Override
    public Response query(RequestActor actor, Request request) {
        // One account's questions are counted across every server before any connection, lock or model is used.
        take(actor);
        var state = phases.start(actor, request);
        models.understand(state);
        Prepared prepared = null;
        for (int attempt = 1; prepared == null; attempt++) {
            boolean retry = attempt < 2;
            phases.retrieve(actor, state);
            models.rerank(state);
            prepared = phases.select(actor, state, retry);
        }
        var generated = models.generate(prepared);
        return phases.finish(actor, prepared, generated);
    }

    @Override
    public List<Found> search(RequestActor actor, Request request) {
        take(actor);
        var state = phases.start(actor, request);
        models.understand(state);
        phases.retrieve(actor, state);
        models.rerank(state);
        return phases.found(actor, state);
    }

    private void take(RequestActor actor) {
        var decision = limit.take(actor.accountId().toString());
        if (!decision.allowed()) {
            throw new RateLimitedException(ErrorCode.QUERY_RATE_LIMITED, decision.retryAfterSeconds());
        }
    }
}
