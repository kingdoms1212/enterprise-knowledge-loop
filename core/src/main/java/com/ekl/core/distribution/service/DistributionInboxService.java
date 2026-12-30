// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
package com.ekl.core.distribution.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.common.support.CursorPage;
import com.ekl.core.distribution.DistributionInbox;

public interface DistributionInboxService {
    CursorPage<DistributionInbox.Item> list(RequestActor actor, String cursor, int limit);
}
