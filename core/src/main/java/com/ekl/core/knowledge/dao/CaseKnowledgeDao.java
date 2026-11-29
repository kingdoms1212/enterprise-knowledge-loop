package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;
import com.ekl.core.knowledge.NewKnowledge;

public interface CaseKnowledgeDao {
    Optional<ClosedCase> lock(UUID organization, UUID id);
    Optional<NewKnowledge.Created> draft(UUID id);
    void register(UUID id, UUID version);
    void requested(UUID id, UUID actor);
    void requireApplicability(UUID outcome, String applicability);
    UUID outcome(ClosedCase source, String applicability);

    record ClosedCase(UUID id, UUID handler, UUID department, Integer classification, long revision, String state,
                      String closeType, String note, UUID decision, UUID outcome, String result,
                      String summary, String applicability, String limitations) {}
}
