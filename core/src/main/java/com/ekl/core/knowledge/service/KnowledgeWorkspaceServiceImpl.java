// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession), 잠금은 CommandBlo로
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.knowledge.service;

import java.util.UUID;

import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.page.CursorPage;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.knowledge.KnowledgeWorkspace;
import com.ekl.core.knowledge.blo.KnowledgeWorkspaceBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class KnowledgeWorkspaceServiceImpl implements KnowledgeWorkspaceService {
    private final CurrentSession sessions;
    private final KnowledgeWorkspaceBlo blo;
    private final CommandBlo commands;

    KnowledgeWorkspaceServiceImpl(CurrentSession sessions, KnowledgeWorkspaceBlo blo, CommandBlo commands) {
        this.sessions = sessions;
        this.blo = blo;
        this.commands = commands;
    }

    @Override
    @Transactional
    public CursorPage<KnowledgeWorkspace.Row> drafts(RequestActor actor, String cursor, int limit) {
        return blo.drafts(current(actor), cursor, limit);
    }

    @Override
    @Transactional
    public CursorPage<KnowledgeWorkspace.Row> reviews(RequestActor actor, String cursor, int limit) {
        return blo.reviews(current(actor), cursor, limit);
    }

    @Override
    @Transactional(noRollbackFor = BusinessException.class)
    public KnowledgeWorkspace.Detail detail(RequestActor actor, UUID version) {
        return blo.detail(current(actor), version);
    }

    private SessionContext current(RequestActor actor) {
        var entry = actor.context() != null ? actor.context() : sessions.current(actor.sessionId(), actor.accountId());
        commands.lockOrganizationForQuery(entry.organizationId());
        return sessions.current(actor);
    }
}
