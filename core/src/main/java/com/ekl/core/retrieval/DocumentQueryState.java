// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 DocumentQueryBlo 안의 중첩 타입을 같은 BLO 패키지의 top-level 타입으로(BLO 작업 상태라 패키지 안 접근 유지)
// [S108] 2027-01-01 BLO 패키지의 DocumentQueryState를 모델 패키지의 DocumentQueryState로: 단계(Service)와 모델 호출(state)이 같이 씀, 필드는 읽기·쓰기 메서드로
package com.ekl.core.retrieval;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.SearchFilter;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.framework.session.SessionContext;

/**
 * The state of one question between its phases: the database phases (Service, short transactions) and the model
 * calls between them (state, no transaction) fill it in turn. A phase does nothing once an early response (no pipeline,
 * no evidence, permission changed) is set.
 */
public final class DocumentQueryState {
    private final UUID id = UUID.randomUUID();
    private final long started = System.nanoTime();
    private final Trace trace = new Trace();
    private SessionContext session;
    private Pipeline pipeline;
    private UUID issueId;
    private String question;
    private int topK;
    private String vector;
    private String keywords;
    private SearchFilter filter;
    private List<Hit> retrieved = List.of();
    private List<Hit> reranked;
    private boolean allFiltered;
    private String config;
    private Response early;

    public UUID id() {
        return id;
    }

    public long started() {
        return started;
    }

    public Trace trace() {
        return trace;
    }

    public SessionContext session() {
        return session;
    }

    public void setSession(SessionContext session) {
        this.session = session;
    }

    public Pipeline pipeline() {
        return pipeline;
    }

    public void setPipeline(Pipeline pipeline) {
        this.pipeline = pipeline;
    }

    public UUID issueId() {
        return issueId;
    }

    public void setIssueId(UUID issueId) {
        this.issueId = issueId;
    }

    public String question() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public int topK() {
        return topK;
    }

    public void setTopK(int topK) {
        this.topK = topK;
    }

    public String vector() {
        return vector;
    }

    public void setVector(String vector) {
        this.vector = vector;
    }

    public String keywords() {
        return keywords;
    }

    public void setKeywords(String keywords) {
        this.keywords = keywords;
    }

    public SearchFilter filter() {
        return filter;
    }

    public void setFilter(SearchFilter filter) {
        this.filter = filter;
    }

    public List<Hit> retrieved() {
        return retrieved;
    }

    public void setRetrieved(List<Hit> retrieved) {
        this.retrieved = retrieved;
    }

    public List<Hit> reranked() {
        return reranked;
    }

    public void setReranked(List<Hit> reranked) {
        this.reranked = reranked;
    }

    public boolean allFiltered() {
        return allFiltered;
    }

    public void setAllFiltered(boolean allFiltered) {
        this.allFiltered = allFiltered;
    }

    public String config() {
        return config;
    }

    public void setConfig(String config) {
        this.config = config;
    }

    public Response early() {
        return early;
    }

    public void setEarly(Response early) {
        this.early = early;
    }
}
