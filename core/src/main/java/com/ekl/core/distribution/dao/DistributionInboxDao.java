// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
package com.ekl.core.distribution.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.distribution.DistributionInbox;

public interface DistributionInboxDao {
    List<UUID> candidates(SessionContext session, UUID after, int limit);
    Optional<DistributionInbox.Item> item(SessionContext session, ResourceReadScope scope);
}
