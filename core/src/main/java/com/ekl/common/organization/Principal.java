// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 권한 주체(iam.principals) 한 줄
package com.ekl.common.organization;

import java.util.UUID;

/** Who a rule names: a user, a department, a group, a role or a service account. */
public record Principal(UUID id, UUID organizationId, String kind, UUID userId, UUID departmentId) {
}
