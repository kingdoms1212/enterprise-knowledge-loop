// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.issue.IntakeChange;

public interface IssueIntakeDao {
    Optional<UUID> primaryDepartment(SessionContext session);
    boolean validCustomer(UUID organization, UUID customer);
    Optional<UUID> duplicate(UUID organization, byte[] hash, String channel, String externalId);
    void create(SessionContext session, UUID id, UUID department, String channel, boolean synthetic, String externalId,
                byte[] hash, IntakeChange.Intake input, String blob, byte[] blobHash, int size);
    Optional<LockedVoice> lock(UUID organization, UUID id);

    record LockedVoice(String title, String product, String status, long version, int classification, UUID received,
                       String proposedType, String proposedUrgency, String proposedDepartment) {
    }
}
