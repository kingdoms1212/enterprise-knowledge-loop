// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.common.acl;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Design 3.15.2: resources nobody can read, shown as management information only. */
public final class NoReader {
    private NoReader() {
    }

    public record Resolve(String resolution, String note) {
    }

    /** title is filled only when the caller can READ the resource itself. */
    public record Item(UUID id, UUID resourceId, String resourceType, String ownerDepartment, Integer classification,
                       String detectedBy, OffsetDateTime detectedAt, String title, boolean canRequestEmergency) {
    }
}
