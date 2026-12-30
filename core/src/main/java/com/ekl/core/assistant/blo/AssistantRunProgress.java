// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AssistantBlo 안의 중첩 타입을 같은 BLO 패키지의 top-level 타입으로(BLO 작업 상태라 패키지 안 접근 유지)
package com.ekl.core.assistant.blo;

import com.ekl.core.ai.AssistantPort;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.assistant.Assistant;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The state of one run between its phases. Only this package changes it. */
public final class AssistantRunProgress {
    final UUID id = UUID.randomUUID();
    final long started = System.nanoTime();
    RequestActor actor;
    SessionContext session;
    long epoch;
    UUID issueId;
    long issueVersion;
    String title;
    String text;
    String prompt;
    String model;
    Map<String, Object> current = Map.of();
    final List<String> tools = new ArrayList<>();
    final List<String> kinds = new ArrayList<>();
    final List<TriagePort.Candidate> departmentKeys = new ArrayList<>();
    final Map<String, AssistantCandidateDepartment> departments = new LinkedHashMap<>();
    /** Every key the model has seen, with what it stands for. Only these keys can be opened or cited. */
    final Map<String, Assistant.Result> keys = new LinkedHashMap<>();
    final List<AssistantPort.Done> history = new ArrayList<>();
    int steps;

    AssistantRunProgress() {
    }

    public UUID id() {
        return id;
    }

    public RequestActor actor() {
        return actor;
    }

    public UUID issueId() {
        return issueId;
    }

    public int steps() {
        return steps;
    }

    public long startedNanos() {
        return started;
    }
}
