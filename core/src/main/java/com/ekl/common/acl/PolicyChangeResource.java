// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 PolicyChangeQueryDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.common.acl;

import com.ekl.common.acl.PolicyChange;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public record PolicyChangeResource(UUID id, UUID organization, String type, UUID department, UUID acl, Long revision, long rowVersion,
                Integer classification, UUID parent, String origin, boolean inherit, UUID directAcl, boolean blocked) {}
