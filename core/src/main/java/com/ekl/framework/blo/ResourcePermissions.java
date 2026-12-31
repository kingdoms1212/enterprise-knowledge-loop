// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 조회·쓰기 템플릿이 부르는 권한 판정(구현은 common/acl의 AuthorizationBlo)
package com.ekl.framework.blo;

import java.util.UUID;

import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.session.SessionContext;

/**
 * Permission checks as the base BLO templates call them. The framework only names them; the permission layer
 * (common/acl AuthorizationBlo) implements them.
 */
public interface ResourcePermissions {
    ReadDecision checkRead(SessionContext session, UUID resourceId, String resourceType);

    ReadDecision check(SessionContext session, UUID resourceId, String resourceType, String action);

    /** The READ condition for lists of secured resources. */
    ReadAccess readFilter(SessionContext session);
}
