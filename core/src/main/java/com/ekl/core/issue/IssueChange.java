// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S024] 2026-11-29 지식화를 종결 옵션으로
package com.ekl.core.issue;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class IssueChange {
    private IssueChange() {
    }

    public record Decide(String decision, String reason, @JsonProperty("analysis_id") UUID analysis,
                         @JsonProperty("expected_version") Long expectedVersion) {
    }

    public record Handler(@JsonProperty("handler_id") UUID id, String reason,
                          @JsonProperty("expected_version") Long expectedVersion) {}

    public record HandlerOption(UUID id, String name) {}

    /** AI knowledge setting while the Case is open (design 3.3.5). */
    public record KnowledgeSetting(Boolean enabled, @JsonProperty("expected_version") Long expectedVersion) {}

    public record HandlerOptions(UUID current, List<HandlerOption> candidates) {}

    public record Close(@JsonProperty("close_type") String type, @JsonProperty("close_note") String note,
                        Outcome outcome, @JsonProperty("applied_reference") Reference reference,
                        @JsonProperty("expected_version") Long expectedVersion,
                        @JsonProperty("keep_as_knowledge") Boolean keepAsKnowledge) {
        /** Close option "지식으로 남기기" (ADR18). null keeps the setting chosen while processing. */
        public Close(String type, String note, Outcome outcome, Reference reference, Long expectedVersion) {
            this(type, note, outcome, reference, expectedVersion, null);
        }
    }

    public record Outcome(String result, String summary, String applicability, String limitations) {
    }

    public record Reference(@JsonProperty("document_version_id") UUID document,
                            @JsonProperty("knowledge_version_id") UUID knowledge, String reason) {
    }

    /** Link types: duplicate, related, blocks (precedes), caused by (ITIL problem role). */
    public record Link(@JsonProperty("target_issue_id") UUID target, @JsonProperty("link_type") String type, String note) {
    }

    public record LinkRemoval(String reason) {
    }

    /** Close an issue as a duplicate of another issue; the DUPLICATE_OF link is mandatory (CR94). */
    public record Duplicate(@JsonProperty("target_issue_id") UUID target, String note,
                            @JsonProperty("expected_version") Long expectedVersion) {
    }
}
