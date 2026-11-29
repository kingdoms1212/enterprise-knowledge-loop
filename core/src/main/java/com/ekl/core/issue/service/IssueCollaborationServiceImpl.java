package com.ekl.core.issue.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.blo.IssueCollaborationBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueCollaborationServiceImpl implements IssueCollaborationService {
    private final IssueCollaborationBlo blo;

    IssueCollaborationServiceImpl(IssueCollaborationBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueCollaboration.Tasks forCase(RequestActor actor, UUID caseId) {
        return blo.forCase(actor, caseId);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<IssueCollaboration.Task> received(RequestActor actor) {
        return blo.received(actor);
    }

    @Override
    @Transactional
    public CommandResult request(RequestActor actor, UUID caseId, String key, IssueCollaboration.Request input) {
        return blo.request(actor, caseId, key, input);
    }

    @Override
    @Transactional
    public CommandResult transition(RequestActor actor, UUID taskId, String command, IssueCollaboration.Transition input) {
        return blo.transition(actor, taskId, command, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueCollaboration.Records records(RequestActor actor, UUID taskId) {
        return blo.records(actor, taskId);
    }

    @Override
    @Transactional
    public UUID opinion(RequestActor actor, UUID taskId, IssueCollaboration.Opinion input) {
        return blo.opinion(actor, taskId, input);
    }

    @Override
    @Transactional
    public UUID action(RequestActor actor, UUID taskId, IssueCollaboration.Action input) {
        return blo.action(actor, taskId, input);
    }

    @Override
    @Transactional
    public UUID reference(RequestActor actor, UUID taskId, IssueCollaboration.Reference input) {
        return blo.reference(actor, taskId, input);
    }
}
