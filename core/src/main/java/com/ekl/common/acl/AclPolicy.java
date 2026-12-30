// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.acl;

import java.util.UUID;

import com.ekl.framework.dao.Column;

public record AclPolicy(@Column("resource_id") UUID id, UUID aclId, @Column("policy_revision") long revision,
                        @Column("acl_origin") String origin, int classificationLevel) {
}
