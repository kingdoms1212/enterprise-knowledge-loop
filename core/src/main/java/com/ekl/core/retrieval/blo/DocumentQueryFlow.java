// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 DocumentQueryBlo 안의 중첩 타입을 같은 BLO 패키지의 top-level 타입으로(BLO 작업 상태라 패키지 안 접근 유지)
package com.ekl.core.retrieval.blo;

import com.ekl.common.acl.SearchFilter;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.framework.session.SessionCheck;
import com.ekl.framework.session.SessionContext;
import java.util.List;
import java.util.UUID;

/**
 * The state of one question between its phases. Only this package reads it; a phase does nothing once an early
 * response (no pipeline, no evidence, permission changed) is set.
 */
public final class DocumentQueryFlow {
    final UUID id = UUID.randomUUID();
    final long started = System.nanoTime();
    final Trace trace = new Trace();
    SessionContext session;
    Pipeline pipeline;
    UUID issueId;
    String question;
    int topK;
    String vector;
    String keywords;
    SearchFilter filter;
    List<Hit> retrieved = List.of();
    List<Hit> reranked;
    boolean allFiltered;
    String config;
    Response early;

    public DocumentQueryFlow() {
    }
}
