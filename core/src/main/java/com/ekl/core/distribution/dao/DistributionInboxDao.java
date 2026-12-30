// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S090] 2026-12-30 받은 배포 목록을 권한 조건 SQL 한 번으로
package com.ekl.core.distribution.dao;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.distribution.DistributionInbox;

public interface DistributionInboxDao {
    /** One inbox page the READ filter allows, by version id after {@code after}. */
    List<DistributionInbox.Item> page(SessionContext session, com.ekl.framework.dao.ReadAccess read, UUID after, int limit);
}
