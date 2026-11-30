// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.common.acl;

import java.util.UUID;

/**
 * A request to create or recalculate a resource policy from its department template.
 *
 * <p>{@code receivedDepartmentId} and {@code primaryDepartmentId} resolve the template relation subjects
 * {@code RECEIVED_DEPARTMENT} and {@code PRIMARY_DEPARTMENT}. A relation without a value grants nothing.
 */
public record ResourcePolicyRegistration(UUID organizationId, UUID actorId, UUID resourceId, String resourceType,
                                         UUID departmentId, Integer classification, UUID parentId,
                                         UUID receivedDepartmentId, UUID primaryDepartmentId) {

    /** Registration with the default relations of the resource type. */
    public ResourcePolicyRegistration(UUID organizationId, UUID actorId, UUID resourceId, String resourceType,
                                      UUID departmentId, Integer classification, UUID parentId) {
        this(organizationId, actorId, resourceId, resourceType, departmentId, classification, parentId,
                "ISSUE".equals(resourceType) ? departmentId : null, null);
    }
}
