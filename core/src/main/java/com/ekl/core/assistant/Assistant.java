// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: 실행·단계·제안 화면 모델과 요청
package com.ekl.core.assistant;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Read models and requests of the VOC assistant (R60). A run belongs to the person who started it; its steps and
 * proposal are shown only to that person, and every result title is checked again against their permissions now.
 */
public final class Assistant {
    private Assistant() {
    }

    /** Runs of this issue the reader started, newest first. enabled is false when the assistant is switched off. */
    public record Runs(boolean enabled, List<Run> runs) {
    }

    public record Run(UUID id, String state, @JsonProperty("stop_reason") String stopReason, int steps, String model,
                      @JsonProperty("prompt_version") String promptVersion,
                      @JsonProperty("started_at") OffsetDateTime startedAt,
                      @JsonProperty("finished_at") OffsetDateTime finishedAt, List<Step> history, Proposal proposal) {
    }

    public record Step(int step, String kind, String tool, String argument, String outcome, List<Result> results,
                       List<String> flags, @JsonProperty("latency_ms") int latencyMs) {
    }

    /** title is null when the reader can no longer open the result. */
    public record Result(String key, String kind, UUID id, String title) {
    }

    /** before and after are shown side by side so the person approving sees exactly what changes. */
    public record Proposal(UUID id, String kind, Map<String, Object> before, Map<String, Object> after, String reason,
                           List<Result> evidence, String state, @JsonProperty("decision_note") String decisionNote) {
    }

    /** handler_id is needed only to approve a TRIAGE proposal (the existing triage API needs a handler). */
    public record Approve(@JsonProperty("handler_id") UUID handler, String note) {
    }

    public record Reject(String reason) {
    }

    /** The result of an approval: APPROVED, or STALE when the issue changed after the proposal (nothing runs). */
    public record Decided(@JsonProperty("proposal_id") UUID proposalId, String state) {
    }
}
