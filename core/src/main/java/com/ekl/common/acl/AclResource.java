// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AclDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.common.acl;

import com.ekl.common.acl.AclPolicy;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.framework.dao.TableDao;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A policy the department owns. The name and fields stay as the succession impact hash had them (the hash is the
 * record's text), so an event previewed before this change still matches.
 */
public record AclResource(UUID id, long revision, Integer classification) {
}
