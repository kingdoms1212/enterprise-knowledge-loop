package com.ekl.core.casework.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.casework.CaseCollaboration;

public interface CaseCollaborationService {
    CaseCollaboration.Tasks forCase(RequestActor actor, UUID caseId);
    List<CaseCollaboration.Task> received(RequestActor actor);
    CommandResult request(RequestActor actor, UUID caseId, String key, CaseCollaboration.Request input);
    CommandResult transition(RequestActor actor, UUID taskId, String command, CaseCollaboration.Transition input);
    CaseCollaboration.Records records(RequestActor actor, UUID taskId);
    UUID opinion(RequestActor actor, UUID taskId, CaseCollaboration.Opinion opinion);
    UUID action(RequestActor actor, UUID taskId, CaseCollaboration.Action action);
    UUID reference(RequestActor actor, UUID taskId, CaseCollaboration.Reference reference);
}
