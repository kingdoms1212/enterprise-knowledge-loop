package com.ekl.core.issue.blo;

import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.support.CommandResult;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;

public interface IssueCommandBlo {
    /** Triage is a state change of the same issue (ADR18). Returns the new row version. */
    long confirmTriage(SessionContext session, TriagedIssue issue, String fromState);
    CommandResult addLink(RequestActor actor, UUID id, IssueChange.Link input);
    CommandResult removeLink(RequestActor actor, UUID id, UUID link, IssueChange.LinkRemoval input);
    CommandResult closeDuplicate(RequestActor actor, UUID id, String key, IssueChange.Duplicate input);

    IssueChange.HandlerOptions handlerOptions(RequestActor actor, UUID id);
    CommandResult changeHandler(RequestActor actor, UUID id, IssueChange.Handler input);
    CommandResult setKnowledge(RequestActor actor, UUID id, IssueChange.KnowledgeSetting input);

    CommandResult decide(RequestActor actor, UUID id, IssueChange.Decide input);

    CommandResult close(RequestActor actor, UUID id, String key, IssueChange.Close input);
}
