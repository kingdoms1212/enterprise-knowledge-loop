// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.issue.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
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
