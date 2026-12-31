// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.core.distribution.blo;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.acl.AuthorizedPage;
import com.ekl.framework.page.CursorPage;
import com.ekl.core.distribution.DistributionInbox;
import com.ekl.core.distribution.dao.DistributionInboxDao;
import org.springframework.stereotype.Component;

@Component
class DistributionInboxBloImpl implements DistributionInboxBlo {
    private final DistributionInboxDao dao;
    private final AuthorizationBlo authorization;

    DistributionInboxBloImpl(DistributionInboxDao dao, AuthorizationBlo authorization) {
        this.dao = dao;
        this.authorization = authorization;
    }

    @Override
    public CursorPage<DistributionInbox.Item> list(SessionContext session, String cursor, int limit) {
        return AuthorizedPage.filtered(session, cursor, limit, authorization,
                (read, after, size) -> dao.page(session, read, after, size), DistributionInbox.Item::versionId);
    }
}
