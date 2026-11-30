// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.organization;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class DepartmentSuccession {
    private DepartmentSuccession() {}
    public record Create(@JsonProperty("from_department_id") UUID source,
                         @JsonProperty("to_department_id") UUID successor,
                         @JsonProperty("effective_at") OffsetDateTime effectiveAt) {}
    public record Change(@JsonProperty("expected_version") Long version, String reason) {}
    public record Approval(@JsonProperty("approval_kind") String kind,
                           @JsonProperty("expected_version") Long version, String comment) {}
    public record Department(UUID id, String name) {}
    public record Event(UUID id, UUID source, UUID successor, UUID author, String state, long version,
                        OffsetDateTime effectiveAt, Integer resources, Integer highClass, String impactHash) {}
    public record Item(UUID resourceId, String resourceType, Integer classificationLevel, String state) {}
    public record Dashboard(List<Event> events, List<Department> departments, boolean canManage, boolean canApprovePolicy) {}
}
