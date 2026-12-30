// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: ACL 규칙 묶음(iam.acls) 한 줄
package com.ekl.common.acl;

import java.util.UUID;

/** A set of ACL rules, stored once per organization and canonical content (rows of {@code iam.aces}). */
public record AclRuleSet(UUID id, UUID organizationId, byte[] canonicalHash) {
}
