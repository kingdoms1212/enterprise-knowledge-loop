// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AuthorizationDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
// [S109] 2027-01-01 조회용 연결 행(closure)이 있는지 같이 읽음: 없으면 목록 SQL처럼 닫힘
package com.ekl.common.acl;

import com.ekl.framework.session.SessionContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One unreleased dependency of a resource: the source, the action needed on it, and whether the search lookup row
 * (resource_dependency_closure) for it exists. A missing lookup row closes the resource, as the list SQL does.
 */
public record AuthorizationDependency(UUID resourceId, String action, boolean indexed) {
}
