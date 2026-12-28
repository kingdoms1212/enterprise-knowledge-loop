// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S071] 2026-12-28 분류 제안에 관련 부서·참고 자료·이유·수동 확인 표시
package com.ekl.core.issue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Read models of the issue workspace: one issue from intake to close (ADR18). */
public final class IssueWorkspace {
    private IssueWorkspace() {
    }

    /** title is the cleaned title; it stays empty until the intake job has cleaned the text. */
    public record Row(UUID id, long issueNo, String title, String state, String channel, String piiStatus,
                      String closedReason, String closeType, OffsetDateTime receivedAt, boolean synthetic) {
    }

    /**
     * The latest triage suggestion. mode: MODEL (local LLM), RULE (keyword rule, no triage prompt active) or
     * RULE_FALLBACK (the model failed; manualCheck). references are only those the reader can open now.
     */
    public record Proposal(String type, String urgency, String department, String mode, List<String> relatedDepartments,
                           List<Reference> references, String reason, boolean manualCheck, String promptVersion) {
        public Proposal withReferences(List<Reference> readable) {
            return new Proposal(type, urgency, department, mode, relatedDepartments, readable, reason, manualCheck,
                    promptVersion);
        }
    }

    public record Reference(UUID id, String title) {
    }

    public record Decision(String description, String reason, OffsetDateTime decidedAt) {
    }

    public record Outcome(String result, String summary, String state) {
    }

    /** A link to another issue. direction OUT means this issue points to the other one. */
    public record Link(UUID id, String type, String direction, UUID issueId, long issueNo, String title, String state,
                       String note) {
    }

    public record Detail(Row issue, String cleanText, String productCode, String urgencyHint, long rowVersion,
                         Proposal proposal, String department, String type, String urgency, String closeNote,
                         Decision decision, Outcome outcome, List<Link> links, boolean pendingTasks,
                         boolean knowledgeRequested, boolean canTriage, boolean canReadRaw, boolean canDecide,
                         boolean canLink, boolean canDraftKnowledge) {
    }

    /** A readable issue that looks like this one. level is HIGH or MEDIUM; the score itself is not shown. */
    public record Similar(Row issue, String level) {
    }

    public record Raw(String title, String body) {
    }

    public record Capabilities(boolean intake, boolean csvImport, boolean triage) {
    }
}
