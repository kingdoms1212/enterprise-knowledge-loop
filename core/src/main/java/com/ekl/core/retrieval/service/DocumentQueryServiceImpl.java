// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S069] 2026-12-26 임베딩·형태소·재정렬 호출도 조직 잠금·DB 트랜잭션 밖으로, 권한 판 번호가 바뀌면 한 번 다시 검색
// [S074] 2026-12-28 사용자별 질의 횟수 제한: DB·모델에 닿기 전에 Redis 토큰 버킷으로
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구: 질의와 같은 단계·횟수 제한, 생성 없이
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
// [S090] 2026-12-30 세션은 Service 입구에서: 시작 단계의 잠금·세션, 재확인용 SessionCheck를 BLO에 넘김
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.retrieval.service;

import com.ekl.common.support.blo.CommandBlo;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionCheck;
import com.ekl.core.retrieval.blo.DocumentQueryFlow;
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
    private final CurrentSession sessions;
    private final CommandBlo commands;
    private final TransactionTemplate transaction;
    private final com.ekl.framework.ratelimit.RateLimiter limit;

    DocumentQueryServiceImpl(DocumentQueryBlo blo, CurrentSession sessions, CommandBlo commands,
                             PlatformTransactionManager transactions,
                             @org.springframework.beans.factory.annotation.Qualifier("queryLimit")
                             com.ekl.framework.ratelimit.RateLimiter limit) {
        this.blo = blo;
        this.sessions = sessions;
        this.commands = commands;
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
            throw new com.ekl.framework.ratelimit.RateLimitedException(ErrorCode.QUERY_RATE_LIMITED, decision.retryAfterSeconds());
        }
        var recheck = recheck(actor);
        var flow = transaction.execute(status -> start(actor, request));
        blo.understand(flow);
        Prepared prepared = null;
        for (int attempt = 1; prepared == null; attempt++) {
            boolean retry = attempt < 2;
            transaction.executeWithoutResult(status -> blo.retrieve(flow, recheck));
            blo.rerank(flow);
            prepared = transaction.execute(status -> blo.select(flow, retry, recheck));
        }
        var ready = prepared;
        var generated = blo.generate(ready);
        return transaction.execute(status -> blo.finish(ready, generated, recheck));
    }

    /**
     * The question is checked first (400), then the organization's query lock is taken with the session the request
     * carried (or the stored one), and the session is read again under the lock, as before the split.
     */
    private DocumentQueryFlow start(RequestActor actor, Request request) {
        var flow = blo.open(request);
        var entry = actor.context() != null ? actor.context() : sessions.current(actor);
        commands.lockOrganizationForQuery(entry.organizationId());
        blo.start(flow, sessions.current(actor));
        return flow;
    }

    /** The session as it is when a phase checks permissions again (read at that moment, as often as before). */
    private SessionCheck recheck(RequestActor actor) {
        return () -> sessions.current(actor.sessionId(), actor.accountId());
    }
}
