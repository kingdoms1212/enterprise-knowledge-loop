// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
package com.ekl.core.retrieval.service;

import com.ekl.common.auth.RequestActor;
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

    DocumentQueryServiceImpl(DocumentQueryBlo blo, PlatformTransactionManager transactions) {
        this.blo = blo;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Three steps on purpose: search and ordering in one locked transaction, the model call with no transaction, lock
     * or connection, then a second locked transaction that checks permissions again and records the request. The
     * second check is what keeps an answer from using a source whose permission changed while the model was writing.
     */
    @Override
    public Response query(RequestActor actor, Request request) {
        var prepared = transaction.execute(status -> blo.prepare(actor, request));
        var generated = blo.generate(prepared);
        return transaction.execute(status -> blo.finish(actor, prepared, generated));
    }
}
