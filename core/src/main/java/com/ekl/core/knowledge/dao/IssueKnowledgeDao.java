package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;
import com.ekl.common.auth.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;

public interface IssueKnowledgeDao {
    Optional<ClosedCase> lock(UUID organization, UUID id);
    Optional<NewKnowledge.Created> draft(UUID id);
    void register(UUID id, UUID version);
    void requested(UUID id, UUID actor);
    void requireApplicability(UUID outcome, String applicability);
    UUID outcome(ClosedCase source, String applicability);
    Optional<RequestedDraft> claimRequested();
    Optional<UUID> organization(UUID issueId);
    Optional<SessionContext> handlerSession(UUID organization, UUID department, UUID handler);
    void finishRequested(UUID event);
    void failRequested(UUID event, String code);

    record RequestedDraft(UUID event, UUID issueId) {}

    record ClosedCase(String title, UUID id, UUID handler, UUID department, Integer classification, long revision, String state,
                      String closeType, String note, UUID decision, UUID outcome, String result,
                      String summary, String applicability, String limitations) {}
}
