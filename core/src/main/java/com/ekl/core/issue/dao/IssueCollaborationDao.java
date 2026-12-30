// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.issue.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.issue.IssueCollaboration;

public interface IssueCollaborationDao {
    List<IssueCollaboration.Task> forIssue(UUID organization, UUID issueId);
    List<IssueCollaboration.Task> received(SessionContext session);
    Optional<IssueCollaboration.Task> find(UUID organization, UUID taskId);
    Optional<RecordContext> recordContext(UUID organization, UUID issueId);
    boolean supportsCollaboration(UUID issueId);
    List<IssueCollaboration.Department> targetDepartments(UUID organization, UUID primary);
    UUID create(SessionContext session, UUID issueId, UUID primary, IssueCollaboration.Request input);
    void change(IssueCollaboration.Task task, String status, UUID assignee, String completion);
    void addTransition(UUID task, String from, String to, UUID actor, String reason);
    UUID addOpinion(IssueCollaboration.Task task, UUID actor, IssueCollaboration.Opinion opinion);
    UUID addAction(IssueCollaboration.Task task, UUID actor, UUID decision, String description);
    UUID addReference(IssueCollaboration.Task task, UUID actor, IssueCollaboration.Reference reference, byte[] policyHash);
    List<IssueCollaboration.Entry> entries(UUID task);
    List<ReferenceRow> references(UUID task);

    record RecordContext(UUID department, String state, UUID decision) {}

    record ReferenceRow(UUID id, UUID document, UUID knowledge, String usage, String reason) {}
}
