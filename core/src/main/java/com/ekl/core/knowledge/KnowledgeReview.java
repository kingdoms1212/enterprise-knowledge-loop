// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
package com.ekl.core.knowledge;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class KnowledgeReview {
    private KnowledgeReview() {
    }

    /**
     * agreement_add and agreement_exclude adjust the automatic agreement steps before submission (design 6.3.4):
     * add a department with a reason, or leave out an automatically composed one with a reason shown to the approver.
     */
    public record Submit(String reason, @JsonProperty("expected_version") Long expectedVersion,
                         @JsonProperty("agreement_add") java.util.List<Adjustment> agreementAdd,
                         @JsonProperty("agreement_exclude") java.util.List<Adjustment> agreementExclude) {
        public java.util.List<Adjustment> adds() {
            return agreementAdd == null ? java.util.List.of() : agreementAdd;
        }

        public java.util.List<Adjustment> excludes() {
            return agreementExclude == null ? java.util.List.of() : agreementExclude;
        }
    }

    public record Adjustment(@JsonProperty("department_id") UUID department, String reason) {
    }

    public record LineDepartment(UUID id, String name) {
    }

    /** The line that submission will compose, for the drafter to adjust before submitting. */
    public record LinePreview(java.util.List<LineDepartment> agreements, LineDepartment finalDepartment,
                              java.util.List<LineDepartment> departments) {
    }

    public record Decision(String decision, String reason, @JsonProperty("expected_version") Long expectedVersion) {
    }

    public record Step(UUID id, String state, long rowVersion, boolean canDecide, String reason, String kind) {
    }

    public record Version(UUID id, UUID author, UUID department, String state, long revision,
                          byte[] contentHash, byte[] aclHash, byte[] policyHash, UUID submission) {
    }

    public record Pending(UUID id, UUID line, UUID knowledge, UUID version, UUID department, UUID drafter,
                          String state, long revision, String reason, String kind) {
    }
}
