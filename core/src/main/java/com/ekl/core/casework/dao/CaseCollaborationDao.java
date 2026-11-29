package com.ekl.core.casework.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.casework.CaseCollaboration;

public interface CaseCollaborationDao {
    List<CaseCollaboration.Task> forCase(UUID organization, UUID caseId);
    List<CaseCollaboration.Task> received(SessionContext session);
    Optional<CaseCollaboration.Task> find(UUID organization, UUID taskId);
    Optional<RecordContext> recordContext(UUID organization, UUID caseId);
    boolean supportsCollaboration(UUID caseId);
    List<CaseCollaboration.Department> targetDepartments(UUID organization, UUID primary);
    UUID create(SessionContext session, UUID caseId, UUID primary, CaseCollaboration.Request input);
    void change(CaseCollaboration.Task task, String status, UUID assignee, String completion);
    void addTransition(UUID task, String from, String to, UUID actor, String reason);
    UUID addOpinion(CaseCollaboration.Task task, UUID actor, CaseCollaboration.Opinion opinion);
    UUID addAction(CaseCollaboration.Task task, UUID actor, UUID decision, String description);
    UUID addReference(CaseCollaboration.Task task, UUID actor, CaseCollaboration.Reference reference, byte[] policyHash);
    List<CaseCollaboration.Entry> entries(UUID task);
    List<ReferenceRow> references(UUID task);

    record RecordContext(UUID department, String state, UUID decision) {}

    record ReferenceRow(UUID id, UUID document, UUID knowledge, String usage, String reason) {}
}
