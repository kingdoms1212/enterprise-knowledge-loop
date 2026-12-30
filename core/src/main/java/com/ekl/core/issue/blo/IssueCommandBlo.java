// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.issue.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;

public interface IssueCommandBlo {
    /** Triage is a state change of the same issue (ADR18). Returns the new row version. */
    long confirmTriage(SessionContext session, TriagedIssue issue, String fromState);
    CommandResult addLink(SessionContext session, UUID id, IssueChange.Link input);
    CommandResult removeLink(SessionContext session, UUID id, UUID link, IssueChange.LinkRemoval input);
    CommandResult closeDuplicate(SessionContext session, UUID id, String key, IssueChange.Duplicate input);

    IssueChange.HandlerOptions handlerOptions(SessionContext session, UUID id);
    CommandResult changeHandler(SessionContext session, UUID id, IssueChange.Handler input);
    CommandResult setKnowledge(SessionContext session, UUID id, IssueChange.KnowledgeSetting input);

    CommandResult decide(SessionContext session, UUID id, IssueChange.Decide input);

    CommandResult close(SessionContext session, UUID id, String key, IssueChange.Close input);
}
