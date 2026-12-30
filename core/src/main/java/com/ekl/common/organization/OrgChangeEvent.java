// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 조직 변경 사건(iam.org_change_events) 한 줄
package com.ekl.common.organization;

import java.util.UUID;

/** An organization change (department abolished with a successor) and where it stands. */
public record OrgChangeEvent(UUID id, UUID organizationId, String changeType, UUID departmentId, String status,
                             long rowVersion) {
}
