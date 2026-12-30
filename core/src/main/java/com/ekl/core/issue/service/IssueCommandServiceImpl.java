// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.issue.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;
import com.ekl.core.issue.blo.IssueCommandBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueCommandServiceImpl implements IssueCommandService {
    private final CurrentSession sessions;
    private final IssueCommandBlo blo;

    IssueCommandServiceImpl(IssueCommandBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional
    public CommandResult addLink(RequestActor actor, UUID id, IssueChange.Link input) {
        return blo.addLink(sessions.current(actor), id, input);
    }

    @Override
    @Transactional
    public CommandResult removeLink(RequestActor actor, UUID id, UUID link, IssueChange.LinkRemoval input) {
        return blo.removeLink(sessions.current(actor), id, link, input);
    }

    @Override
    @Transactional
    public CommandResult closeDuplicate(RequestActor actor, UUID id, String key, IssueChange.Duplicate input) {
        return blo.closeDuplicate(sessions.current(actor), id, key, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueChange.HandlerOptions handlerOptions(RequestActor actor, UUID id) {
        return blo.handlerOptions(sessions.current(actor), id);
    }

    @Override
    @Transactional
    public CommandResult changeHandler(RequestActor actor, UUID id, IssueChange.Handler input) {
        return blo.changeHandler(sessions.current(actor), id, input);
    }

    @Override
    @Transactional
    public CommandResult setKnowledge(RequestActor actor, UUID id, IssueChange.KnowledgeSetting input) {
        return blo.setKnowledge(sessions.current(actor), id, input);
    }

    @Override
    @Transactional
    public CommandResult decide(RequestActor actor, UUID id, IssueChange.Decide input) {
        return blo.decide(sessions.current(actor), id, input);
    }

    @Override
    @Transactional
    public CommandResult close(RequestActor actor, UUID id, String key, IssueChange.Close input) {
        return blo.close(sessions.current(actor), id, key, input);
    }
}
