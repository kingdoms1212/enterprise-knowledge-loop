// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.common.acl.dao;

import com.ekl.common.acl.EmergencyAccessGrantDetail;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmergencyAccessDao {
    UUID create(UUID organization, UUID resource, UUID requester, String reason, int minutes);

    Optional<EmergencyAccessGrantDetail> lock(UUID organization, UUID id);

    List<EmergencyAccessGrantDetail> list(UUID organization, UUID requester, String state);

    void approve(EmergencyAccessGrantDetail grant, UUID actor, String reason, OffsetDateTime from, OffsetDateTime until);

    void reject(EmergencyAccessGrantDetail grant, UUID actor, String reason);

    void revoke(EmergencyAccessGrantDetail grant, UUID actor, String reason);

    void cancel(EmergencyAccessGrantDetail grant);



}
