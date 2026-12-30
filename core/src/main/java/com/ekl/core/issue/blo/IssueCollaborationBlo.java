// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.issue.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.issue.IssueCollaboration;

public interface IssueCollaborationBlo {
    IssueCollaboration.Tasks forIssue(SessionContext session, UUID issueId);
    List<IssueCollaboration.Task> received(SessionContext session);
    CommandResult request(SessionContext session, UUID issueId, String key, IssueCollaboration.Request input);
    CommandResult transition(SessionContext session, UUID taskId, String command, IssueCollaboration.Transition input);
    IssueCollaboration.Records records(SessionContext session, UUID taskId);
    UUID opinion(SessionContext session, UUID taskId, IssueCollaboration.Opinion opinion);
    UUID action(SessionContext session, UUID taskId, IssueCollaboration.Action action);
    UUID reference(SessionContext session, UUID taskId, IssueCollaboration.Reference reference);
}
