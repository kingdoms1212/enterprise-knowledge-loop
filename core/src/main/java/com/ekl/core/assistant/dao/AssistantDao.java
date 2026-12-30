// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미 실행·단계·제안 기록
package com.ekl.core.assistant.dao;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

public interface AssistantDao {
    record Department(UUID id, String name, String duty) {}

    /** One stored step; results is the JSON array as text. */
    record StepRow(int step, String kind, String tool, String argument, String outcome, String results,
                   List<String> flags, int latencyMs) {}

    record RunRow(UUID id, String state, String stopReason, int steps, String model, String promptVersion,
                  java.time.OffsetDateTime startedAt, java.time.OffsetDateTime finishedAt) {}

    record ProposalRow(UUID id, UUID runId, UUID issueId, UUID actor, String kind, String before, String after,
                       String reason, String evidence, long issueVersion, String state, String decisionNote) {}

    long policyEpoch(UUID organization);

    List<Department> departments(UUID organization, int limit);

    /** Marks this person's runs on the issue that have been RUNNING longer than {@code age} as abandoned. */
    void abandonStale(UUID issue, UUID actor, Duration age);

    /** False when this person already has a run going on the issue. */
    boolean start(UUID id, SessionContext session, UUID issue, long epoch, long issueVersion, String prompt);

    void addStep(UUID run, StepRow step);

    void finish(UUID run, String state, String stopReason, int steps, String model);

    void addProposal(UUID id, UUID run, SessionContext session, UUID issue, String kind, String before, String after,
                     String reason, String evidence, long issueVersion);

    List<RunRow> runs(UUID issue, UUID actor, int limit);

    List<StepRow> steps(UUID run);

    Optional<ProposalRow> proposalOfRun(UUID run);

    Optional<ProposalRow> lockProposal(UUID organization, UUID id);

    void decide(UUID id, String state, UUID actor, String note);

    void audit(SessionContext session, String action, String targetType, UUID target, String reason, String before,
               String after);
}
