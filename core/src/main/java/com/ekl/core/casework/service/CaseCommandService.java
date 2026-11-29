package com.ekl.core.casework.service;

import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.support.CommandResult;
import com.ekl.core.casework.CaseChange;
import com.ekl.core.casework.TriagedVoice;

public interface CaseCommandService {
    UUID createFromTriage(SessionContext session, TriagedVoice voice);

    long linkFromTriage(SessionContext session, UUID caseId, TriagedVoice voice);

    CaseChange.HandlerOptions handlerOptions(RequestActor actor, UUID id);
    CommandResult changeHandler(RequestActor actor, UUID id, CaseChange.Handler input);
    CommandResult setKnowledge(RequestActor actor, UUID id, CaseChange.KnowledgeSetting input);

    CommandResult decide(RequestActor actor, UUID id, CaseChange.Decide input);

    CommandResult close(RequestActor actor, UUID id, String key, CaseChange.Close input);
}
