package com.ekl.core.knowledge.service;

import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.core.knowledge.CaseKnowledge;
import com.ekl.core.knowledge.NewKnowledge;

public interface CaseKnowledgeService {
    NewKnowledge.Created create(RequestActor actor, UUID caseId, String key, CaseKnowledge input);
}
