// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.common.acl.dao;

import com.ekl.common.acl.NoReaderRow;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

public interface NoReaderDao {
    /** Single daily run per organization: transaction-scoped try lock. */
    boolean tryDailyLock(UUID organization);

    boolean openAlert(UUID organization, UUID resource);

    void open(UUID organization, UUID resource, String detectedBy, UUID sourceEvent);

    void restore(UUID resource);

    List<NoReaderRow> openAlerts(UUID organization);

    Optional<NoReaderRow> lock(UUID organization, UUID id);

    void resolve(UUID id, String resolution, UUID actor, String note);

}
