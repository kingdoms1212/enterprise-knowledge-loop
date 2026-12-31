// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 여러 업무가 함께 쓰는 사람·배치 조회(쓰기 없음)
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.common.organization.dao;

import java.util.Optional;
import java.util.UUID;
import com.ekl.common.acl.ClearanceDirectory;

/** Reads of people and assignments that several workflows share (clearance, the person of an account). */
public interface DirectoryQueryDao extends ClearanceDirectory {

    Optional<Integer> assignmentClearance(UUID assignment);

    Optional<Integer> accountClearance(UUID organization, UUID account);
}
