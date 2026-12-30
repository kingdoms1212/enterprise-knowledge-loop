// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 권한 주체와 부서(iam.principals·iam.departments)의 유일한 쓰기 DAO
package com.ekl.common.organization.dao;

import java.util.Optional;
import java.util.UUID;

/** The owner of principals and departments: principals made on demand, a department closed by succession. */
public interface DirectoryDao {
    Optional<UUID> departmentPrincipal(UUID organization, UUID department);

    UUID ensureDepartmentPrincipal(UUID organization, UUID department);

    /** The account's USER principal, added when it has none yet. */
    UUID userPrincipal(UUID organization, UUID account);

    /** The department ends now (abolished by an applied succession). */
    void closeDepartment(UUID organization, UUID department);

    /** Sets what an active department of the organization does; false when there is no such department. */
    boolean setDuty(UUID organization, UUID department, String duty);
}
