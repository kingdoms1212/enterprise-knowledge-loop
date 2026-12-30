// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.blo;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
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
