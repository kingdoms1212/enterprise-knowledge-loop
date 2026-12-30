// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 정책 변경 요청(iam.policy_change_requests) 한 줄
package com.ekl.common.acl;

import java.util.UUID;

/** A requested policy change waiting for approval, applied or rejected. */
public record PolicyChangeRequest(UUID id, UUID organizationId, UUID targetResourceId, String changeType, String state,
                                  long rowVersion) {
}
