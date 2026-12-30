// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession), 잠금은 CommandBlo로
package com.ekl.core.distribution.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.page.CursorPage;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.distribution.DistributionInbox;
import com.ekl.core.distribution.blo.DistributionInboxBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DistributionInboxServiceImpl implements DistributionInboxService {
    private final CurrentSession sessions;
    private final CommandBlo commands;
    private final DistributionInboxBlo inbox;

    DistributionInboxServiceImpl(CurrentSession sessions, CommandBlo commands, DistributionInboxBlo inbox) {
        this.sessions = sessions;
        this.commands = commands;
        this.inbox = inbox;
    }

    @Override
    @Transactional(readOnly = true)
    public CursorPage<DistributionInbox.Item> list(RequestActor actor, String cursor, int limit) {
        var entry = actor.context() == null ? sessions.current(actor) : actor.context();
        commands.lockOrganizationForQuery(entry.organizationId());
        return inbox.list(sessions.current(actor), cursor, limit);
    }
}
