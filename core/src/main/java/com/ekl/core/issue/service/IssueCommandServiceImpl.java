// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;
import com.ekl.core.issue.blo.IssueCommandBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueCommandServiceImpl implements IssueCommandService {
    private final IssueCommandBlo blo;

    IssueCommandServiceImpl(IssueCommandBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long confirmTriage(SessionContext session, TriagedIssue issue, String fromState) {
        return blo.confirmTriage(session, issue, fromState);
    }

    @Override
    @Transactional
    public CommandResult addLink(RequestActor actor, UUID id, IssueChange.Link input) {
        return blo.addLink(actor, id, input);
    }

    @Override
    @Transactional
    public CommandResult removeLink(RequestActor actor, UUID id, UUID link, IssueChange.LinkRemoval input) {
        return blo.removeLink(actor, id, link, input);
    }

    @Override
    @Transactional
    public CommandResult closeDuplicate(RequestActor actor, UUID id, String key, IssueChange.Duplicate input) {
        return blo.closeDuplicate(actor, id, key, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueChange.HandlerOptions handlerOptions(RequestActor actor, UUID id) {
        return blo.handlerOptions(actor, id);
    }

    @Override
    @Transactional
    public CommandResult changeHandler(RequestActor actor, UUID id, IssueChange.Handler input) {
        return blo.changeHandler(actor, id, input);
    }

    @Override
    @Transactional
    public CommandResult setKnowledge(RequestActor actor, UUID id, IssueChange.KnowledgeSetting input) {
        return blo.setKnowledge(actor, id, input);
    }

    @Override
    @Transactional
    public CommandResult decide(RequestActor actor, UUID id, IssueChange.Decide input) {
        return blo.decide(actor, id, input);
    }

    @Override
    @Transactional
    public CommandResult close(RequestActor actor, UUID id, String key, IssueChange.Close input) {
        return blo.close(actor, id, key, input);
    }
}
