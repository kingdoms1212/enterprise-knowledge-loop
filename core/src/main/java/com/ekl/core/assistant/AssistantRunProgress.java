// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AssistantBlo 안의 중첩 타입을 같은 BLO 패키지의 top-level 타입으로(BLO 작업 상태라 패키지 안 접근 유지)
// [S103] 2027-01-01 운영 코드에서 부르는 곳이 없는 메서드 지움
// [S108] 2027-01-01 모델 패키지로: 단계(Service)와 모델·도구 호출(flow)이 같이 씀, 필드는 읽기·쓰기 메서드로
package com.ekl.core.assistant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.core.ai.AssistantPort;
import com.ekl.core.ai.TriagePort;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;

/**
 * The state of one run between its phases: the database phases (Service) and the model and tool calls between them
 * (flow) fill it in turn.
 */
public final class AssistantRunProgress {
    private final UUID id = UUID.randomUUID();
    private final long started = System.nanoTime();
    private final List<String> tools = new ArrayList<>();
    private final List<String> kinds = new ArrayList<>();
    private final List<TriagePort.Candidate> departmentKeys = new ArrayList<>();
    private final Map<String, AssistantCandidateDepartment> departments = new LinkedHashMap<>();
    /** Every key the model has seen, with what it stands for. Only these keys can be opened or cited. */
    private final Map<String, Assistant.Result> keys = new LinkedHashMap<>();
    private final List<AssistantPort.Done> history = new ArrayList<>();
    private RequestActor actor;
    private SessionContext session;
    private long epoch;
    private UUID issueId;
    private long issueVersion;
    private String title;
    private String text;
    private String prompt;
    private String model;
    private Map<String, Object> current = Map.of();
    private int steps;

    public UUID id() {
        return id;
    }

    public long started() {
        return started;
    }

    public List<String> tools() {
        return tools;
    }

    public List<String> kinds() {
        return kinds;
    }

    public List<TriagePort.Candidate> departmentKeys() {
        return departmentKeys;
    }

    public Map<String, AssistantCandidateDepartment> departments() {
        return departments;
    }

    public Map<String, Assistant.Result> keys() {
        return keys;
    }

    public List<AssistantPort.Done> history() {
        return history;
    }

    public RequestActor actor() {
        return actor;
    }

    public void setActor(RequestActor actor) {
        this.actor = actor;
    }

    public SessionContext session() {
        return session;
    }

    public void setSession(SessionContext session) {
        this.session = session;
    }

    public long epoch() {
        return epoch;
    }

    public void setEpoch(long epoch) {
        this.epoch = epoch;
    }

    public UUID issueId() {
        return issueId;
    }

    public void setIssueId(UUID issueId) {
        this.issueId = issueId;
    }

    public long issueVersion() {
        return issueVersion;
    }

    public void setIssueVersion(long issueVersion) {
        this.issueVersion = issueVersion;
    }

    public String title() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String text() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String prompt() {
        return prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }

    public String model() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Map<String, Object> current() {
        return current;
    }

    public void setCurrent(Map<String, Object> current) {
        this.current = current;
    }

    public int steps() {
        return steps;
    }

    /** One more step recorded. */
    public void countStep() {
        steps++;
    }
}
