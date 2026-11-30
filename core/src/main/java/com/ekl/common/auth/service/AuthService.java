// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.auth.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;

public interface AuthService {
    List<AssignmentSummary> findActiveAssignments(UUID organizationId, UUID accountId);
}
