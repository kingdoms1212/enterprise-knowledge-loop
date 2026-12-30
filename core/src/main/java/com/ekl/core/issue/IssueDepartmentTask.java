// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 부서 협업 과제(casework.issue_department_tasks) 한 줄
package com.ekl.core.issue;

import java.util.UUID;

/** A department task of an issue; its permission is the issue's. */
public record IssueDepartmentTask(UUID id, UUID issueId, UUID departmentId, String status, long rowVersion) {
}
