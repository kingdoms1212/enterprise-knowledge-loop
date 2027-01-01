// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AuthorizationDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
// [S109] 2027-01-01 parentIndexed: 지금 부모의 조회용 경로 행(resource_policy_paths)이 있는지(없으면 목록 SQL처럼 닫힘)
package com.ekl.common.acl;

import com.ekl.framework.session.SessionContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record AuthorizationPolicy(UUID resourceId, UUID aclId, long revision, Integer classification, boolean blocked,
              UUID parentId, String resourceType, String departmentMode, String customerMode, String projectMode,
              boolean parentIndexed) {
}
