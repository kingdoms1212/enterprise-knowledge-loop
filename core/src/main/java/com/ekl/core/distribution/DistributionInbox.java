// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
package com.ekl.core.distribution;

import java.time.OffsetDateTime;
import java.util.UUID;

public final class DistributionInbox {
    private DistributionInbox() {
    }

    public record Item(UUID id, UUID versionId, String title, int versionNumber,
                       OffsetDateTime deliveredAt, OffsetDateTime acknowledgedAt) {
    }
}
