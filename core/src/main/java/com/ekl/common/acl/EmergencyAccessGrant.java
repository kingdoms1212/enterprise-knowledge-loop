// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 긴급 접근 허가(iam.emergency_access_grants) 한 줄
package com.ekl.common.acl;

import java.util.UUID;

/** An emergency access grant; who may see it is decided by the requester and approver rules, not by READ. */
public record EmergencyAccessGrant(UUID id, UUID organizationId, UUID resourceId, UUID requesterId, String state,
                                   long rowVersion) {
}
