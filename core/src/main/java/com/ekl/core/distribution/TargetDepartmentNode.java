// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S060] 2026-12-09 DAO 안의 record가 Service·Controller API로 새어 나가던 것을 모듈 모델로 옮김
package com.ekl.core.distribution;

import java.util.UUID;

/** A department that can be chosen as a distribution target, with its parent for the tree view. */
public record TargetDepartmentNode(UUID id, String name, UUID parentId) {
}
