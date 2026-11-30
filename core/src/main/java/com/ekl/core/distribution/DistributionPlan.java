// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
package com.ekl.core.distribution;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Manual distribution (design 3.8). include_descendants also targets the sub-departments of each target, and
 * excluded_department_ids removes departments (with their sub-departments) from that set. Targets are a notification;
 * each recipient still needs READ on the version when the worker delivers.
 */
public record DistributionPlan(@JsonProperty("version_id") UUID version,
                               @JsonProperty("department_ids") List<UUID> departments, String reason,
                               @JsonProperty("ack_required") boolean ackRequired,
                               @JsonProperty("include_descendants") Boolean includeDescendants,
                               @JsonProperty("excluded_department_ids") List<UUID> excluded) {
    public boolean descendants() {
        return Boolean.TRUE.equals(includeDescendants);
    }

    public List<UUID> excludedOrEmpty() {
        return excluded == null ? List.of() : excluded;
    }
}
