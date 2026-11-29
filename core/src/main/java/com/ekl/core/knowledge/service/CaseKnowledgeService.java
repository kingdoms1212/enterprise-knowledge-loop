package com.ekl.core.knowledge.service;

import java.util.Optional;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.core.knowledge.CaseKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.CaseKnowledgeDao.RequestedDraft;

public interface CaseKnowledgeService {
    NewKnowledge.Created create(RequestActor actor, UUID caseId, String key, CaseKnowledge input);

    /** Next Case whose AI knowledge setting asked for a draft at close time. */
    Optional<RequestedDraft> nextRequested();
    void draftRequested(RequestedDraft request);
    void failRequested(UUID event, String code);
}
