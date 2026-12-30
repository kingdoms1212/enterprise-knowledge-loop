// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
package com.ekl.core.distribution.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;

public interface DistributionDeliveryDao {
    Optional<Work> nextReady();
    boolean lockReady(Work work);
    List<Recipient> candidates(Work work);
    void deliver(Work work, Recipient recipient);
    void finish(Work work);
    void failRecipient(Work work, Recipient recipient, String error);
    void failWork(Work work, String code);

    record Work(UUID eventId, UUID distributionId, UUID versionId, UUID organizationId, String previousState) {
    }

    record Recipient(SessionContext context, UUID departmentId, String assignmentType) {
    }
}
