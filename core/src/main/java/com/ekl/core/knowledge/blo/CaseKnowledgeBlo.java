package com.ekl.core.knowledge.blo;

import java.util.Optional;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.core.knowledge.CaseKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.CaseKnowledgeDao.RequestedDraft;

public interface CaseKnowledgeBlo {
    NewKnowledge.Created create(RequestActor actor, UUID caseId, String key, CaseKnowledge input);
    Optional<RequestedDraft> nextRequested();
    void draftRequested(RequestedDraft request);
    void failRequested(UUID event, String code);
}
