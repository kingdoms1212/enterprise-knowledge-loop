// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 한 자원을 읽을 수 있다는 판정 결과
package com.ekl.framework.dao;

import java.util.UUID;

/**
 * Permission already decided for one resource by the permission layer (policy id and revision included), so a read
 * returns the row only while that decision still holds.
 */
public interface ReadScope {
    UUID organizationId();

    UUID resourceId();

    /** The condition that {@code resourceExpression} is this resource under the same policy revision. */
    Condition condition(String resourceExpression);
}
