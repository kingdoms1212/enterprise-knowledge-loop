// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S102] 2027-01-01 업무 패키지 순환 끊기: 이 패키지가 정한 인터페이스를 다른 패키지(의존하는 쪽)가 구현
package com.ekl.common.acl;

import java.util.Optional;
import java.util.UUID;

/** Security clearance levels (implemented by the organization directory query DAO). */
public interface ClearanceDirectory {
    Optional<Integer> assignmentClearance(UUID assignment);

    Optional<Integer> accountClearance(UUID organization, UUID account);
}
