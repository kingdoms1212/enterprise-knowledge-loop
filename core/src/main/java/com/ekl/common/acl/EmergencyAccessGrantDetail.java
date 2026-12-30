// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 EmergencyAccessDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.common.acl;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record EmergencyAccessGrantDetail(UUID id, UUID resource, String resourceType, String ownerDepartment, UUID ownerDepartmentId,
             Integer classification, UUID requester, String requesterName, String reason, int minutes, String state,
             OffsetDateTime createdAt, OffsetDateTime expiresAt, String decisionReason, String revokeReason,
             long rowVersion) {
}
