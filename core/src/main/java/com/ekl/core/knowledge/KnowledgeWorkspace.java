// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S013] 2026-11-29 출처 개정 시 지식을 숨기지 않고 재검토 표시
// [S018] 2026-11-29 지식 상신 회수
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
package com.ekl.core.knowledge;

import java.util.List;
import java.util.UUID;

public final class KnowledgeWorkspace {
    private KnowledgeWorkspace() {
    }

    public record Row(UUID id, UUID knowledgeId, String title, int versionNumber, String kind, String state) {
    }

    /**
     * A source of a knowledge version. {@code current} is false when a document source has since been withdrawn or
     * replaced by a newer published version: the knowledge stays readable under its own policy and dependencies,
     * but it needs review and cannot be submitted or approved on the old evidence.
     */
    public record Source(UUID documentId, UUID issueId, String title, Integer versionNumber, String locator,
                         boolean current, UUID id, String role) {
    }

    public record Detail(Row version, String body, long rowVersion, boolean canEdit, boolean canSubmit,
                         KnowledgeReview.Step approval, List<Source> sources, boolean canWithdraw,
                         boolean canDistribute,
                         @com.fasterxml.jackson.annotation.JsonProperty("ai_draft") AiDraft aiDraft) {
    }

    /**
     * [S073] How an issue draft began. draftedBy AI: title and body are the AI original, kept as the model wrote them
     * (edited tells whether the version now differs); TEMPLATE with status FAILED: the model failed and a person writes
     * it. Null for a draft a person started.
     */
    public record AiDraft(@com.fasterxml.jackson.annotation.JsonProperty("drafted_by") String draftedBy,
                          String status, String model, String prompt, String title, String body,
                          @com.fasterxml.jackson.annotation.JsonProperty("error_code") String errorCode,
                          boolean edited, java.time.OffsetDateTime createdAt) {
    }
}
