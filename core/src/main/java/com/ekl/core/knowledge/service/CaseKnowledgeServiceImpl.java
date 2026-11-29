package com.ekl.core.knowledge.service;

import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.core.knowledge.CaseKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.blo.CaseKnowledgeBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CaseKnowledgeServiceImpl implements CaseKnowledgeService {
    private final CaseKnowledgeBlo blo;
    CaseKnowledgeServiceImpl(CaseKnowledgeBlo blo) { this.blo = blo; }

    @Override
    @Transactional
    public NewKnowledge.Created create(RequestActor actor, UUID caseId, String key, CaseKnowledge input) {
        return blo.create(actor, caseId, key, input);
    }
}
