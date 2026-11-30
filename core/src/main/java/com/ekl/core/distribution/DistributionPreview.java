// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S022] 2026-11-29 배포 대상 미리보기
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
package com.ekl.core.distribution;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Design 3.8.2·3.8.4 and API POST /distributions/preview: counts only, never names. A target is a notification, not a
 * permission, so people outside the sharing scope or below the classification are shown as excluded, not granted.
 */
public final class DistributionPreview {
    private DistributionPreview() {
    }

    public record Request(@JsonProperty("version_id") UUID version,
                          @JsonProperty("department_ids") List<UUID> departments,
                          @JsonProperty("include_descendants") Boolean includeDescendants,
                          @JsonProperty("excluded_department_ids") List<UUID> excluded) {
    }

    public record Department(UUID id, String name, boolean withinScope, int people, int readable, int outOfScope,
                             int clearanceShort) {
    }

    /** Totals count each person once even with concurrent assignments in several target departments. */
    public record Result(List<Department> departments, int people, int readable, int outOfScope, int clearanceShort) {
    }
}
