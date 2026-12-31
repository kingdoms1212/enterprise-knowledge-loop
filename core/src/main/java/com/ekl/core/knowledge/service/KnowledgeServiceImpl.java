// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession), 잠금은 CommandBlo로
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S107] 2027-01-01 지식 객체별 Service 하나로(KnowledgeService·KnowledgeService·KnowledgeService를 묶음), 기본 조회는 BaseService
package com.ekl.core.knowledge.service;

import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.knowledge.KnowledgeDraftEdit;
import com.ekl.core.knowledge.KnowledgeRetirement;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import com.ekl.core.knowledge.KnowledgeWorkspace;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.blo.KnowledgeBlo;
import com.ekl.core.knowledge.blo.KnowledgeCommandBlo;
import com.ekl.core.knowledge.blo.KnowledgeDraftBlo;
import com.ekl.core.knowledge.blo.KnowledgeWorkspaceBlo;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.service.BaseServiceImpl;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class KnowledgeServiceImpl extends BaseServiceImpl<KnowledgeVersionSummary, KnowledgeBlo> implements KnowledgeService {
    private final KnowledgeWorkspaceBlo workspace;
    private final CommandBlo commands;
    private final KnowledgeDraftBlo drafts;
    private final KnowledgeCommandBlo knowledge;

    KnowledgeServiceImpl(CurrentSession sessions, KnowledgeBlo blo, KnowledgeWorkspaceBlo workspace,
                         CommandBlo commands, KnowledgeDraftBlo drafts, KnowledgeCommandBlo knowledge) {
        super(sessions, blo);
        this.workspace = workspace;
        this.commands = commands;
        this.drafts = drafts;
        this.knowledge = knowledge;
    }

    @Override
    @Transactional
    public CursorPage<KnowledgeWorkspace.Row> drafts(RequestActor actor, String cursor, int limit) {
        return workspace.drafts(current(actor), cursor, limit);
    }

    @Override
    @Transactional
    public CursorPage<KnowledgeWorkspace.Row> reviews(RequestActor actor, String cursor, int limit) {
        return workspace.reviews(current(actor), cursor, limit);
    }

    @Override
    @Transactional(noRollbackFor = BusinessException.class)
    public KnowledgeWorkspace.Detail detail(RequestActor actor, UUID version) {
        return workspace.detail(current(actor), version);
    }

    private SessionContext current(RequestActor actor) {
        var entry = actor.context() != null ? actor.context() : sessions().current(actor.sessionId(), actor.accountId());
        commands.lockOrganizationForQuery(entry.organizationId());
        return session(actor);
    }

    @Override
    @Transactional
    public NewKnowledge.Created create(RequestActor actor, String key, NewKnowledge input) {
        return drafts.create(session(actor), key, input);
    }

    @Override
    @Transactional
    public NewKnowledge.Created revise(RequestActor actor, java.util.UUID knowledge, java.util.UUID version) {
        return drafts.revise(session(actor), knowledge, version);
    }

    @Override
    @Transactional
    public CommandResult editDraft(RequestActor actor, UUID id, UUID version, KnowledgeDraftEdit input) {
        return knowledge.editDraft(session(actor), id, version, input);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public CommandResult addSource(RequestActor actor, UUID id, UUID version,
                                   com.ekl.core.knowledge.KnowledgeSourceChange input) {
        return knowledge.addSource(session(actor), id, version, input);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public CommandResult removeSource(RequestActor actor, UUID id, UUID version, UUID source, Long expectedVersion) {
        return knowledge.removeSource(session(actor), id, version, source, expectedVersion);
    }

    @Override
    @Transactional
    public CommandResult retire(RequestActor actor, UUID id, UUID version, KnowledgeRetirement input) {
        return knowledge.retire(session(actor), id, version, input);
    }
}
