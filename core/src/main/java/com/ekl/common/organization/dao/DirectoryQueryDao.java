// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 여러 업무가 함께 쓰는 사람·배치 조회(쓰기 없음)
package com.ekl.common.organization.dao;

import java.util.Optional;
import java.util.UUID;

/** Reads of people and assignments that several workflows share (clearance, the person of an account). */
public interface DirectoryQueryDao {

    Optional<Integer> assignmentClearance(UUID assignment);

    Optional<Integer> accountClearance(UUID organization, UUID account);
}
