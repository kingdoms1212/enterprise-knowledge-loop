// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
package com.ekl.core.distribution.blo;

import com.ekl.framework.session.SessionContext;
import com.ekl.common.support.CursorPage;
import com.ekl.core.distribution.DistributionInbox;

public interface DistributionInboxBlo {
    CursorPage<DistributionInbox.Item> list(SessionContext session, String cursor, int limit);
}
