package com.ekl.core.issue.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.issue.IssueCollaboration;

public interface IssueCollaborationService {
    IssueCollaboration.Tasks forIssue(RequestActor actor, UUID issueId);
    List<IssueCollaboration.Task> received(RequestActor actor);
    CommandResult request(RequestActor actor, UUID issueId, String key, IssueCollaboration.Request input);
    CommandResult transition(RequestActor actor, UUID taskId, String command, IssueCollaboration.Transition input);
    IssueCollaboration.Records records(RequestActor actor, UUID taskId);
    UUID opinion(RequestActor actor, UUID taskId, IssueCollaboration.Opinion opinion);
    UUID action(RequestActor actor, UUID taskId, IssueCollaboration.Action action);
    UUID reference(RequestActor actor, UUID taskId, IssueCollaboration.Reference reference);
}
