// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class IntakeChange {
    private IntakeChange() {
    }

    public record Intake(String title, String body, @JsonProperty("received_department_id") UUID departmentId,
                         @JsonProperty("customer_id") UUID customerId, @JsonProperty("product_code") String productCode,
                         @JsonProperty("received_at") OffsetDateTime receivedAt, String channel,
                         @JsonProperty("urgency_hint") String urgency, @JsonProperty("external_id") String externalId) {
    }

    public record ImportResult(@JsonProperty("accepted_count") int acceptedCount,
                               @JsonProperty("duplicate_count") int duplicateCount) {
    }

    public record Triage(@JsonProperty("type_final") String type, @JsonProperty("urgency_final") String urgency,
                         @JsonProperty("primary_department_id") UUID department, @JsonProperty("handler_id") UUID handler,
                         @JsonProperty("related_department_ids") List<UUID> relatedDepartments,
                         @JsonProperty("override_reason") String overrideReason,
                         @JsonProperty("expected_version") Long expectedVersion) {
    }
}
