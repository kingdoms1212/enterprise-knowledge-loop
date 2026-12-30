// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.common.acl.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

public interface NoReaderDao {
    /** Single daily run per organization: transaction-scoped try lock. */
    boolean tryDailyLock(UUID organization);

    List<UUID> organizations();

    /** Documents still in force (not disposed, not deliberately blocked). */
    List<UUID> documents(UUID organization);

    Optional<Integer> classification(UUID organization, UUID resource);

    /** Active account·employment·assignment triples that hold READ through a role and enough clearance. */
    List<SessionContext> candidateReaders(UUID organization, int classification);

    boolean openAlert(UUID resource);

    void open(UUID organization, UUID resource, String detectedBy, UUID sourceEvent);

    void restore(UUID resource);

    List<Row> openAlerts(UUID organization);

    Optional<Row> lock(UUID organization, UUID id);

    boolean disposed(UUID resource);

    void resolve(UUID id, String resolution, UUID actor, String note);

    Optional<String> title(UUID resource);

    record Row(UUID id, UUID resourceId, String resourceType, UUID ownerDepartmentId, UUID ownerParentId,
               String ownerDepartment, Integer classification, String detectedBy, OffsetDateTime detectedAt) {
    }
}
