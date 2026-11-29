package com.ekl.core.knowledge.service;

import java.util.Optional;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.blo.IssueKnowledgeBlo;
import com.ekl.core.knowledge.dao.IssueKnowledgeDao.RequestedDraft;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueKnowledgeServiceImpl implements IssueKnowledgeService {
    private final IssueKnowledgeBlo blo;
    IssueKnowledgeServiceImpl(IssueKnowledgeBlo blo) { this.blo = blo; }

    @Override
    @Transactional
    public NewKnowledge.Created create(RequestActor actor, UUID issueId, String key, IssueKnowledge input) {
        return blo.create(actor, issueId, key, input);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RequestedDraft> nextRequested() {
        return blo.nextRequested();
    }

    @Override
    @Transactional
    public void draftRequested(RequestedDraft request) {
        blo.draftRequested(request);
    }

    @Override
    @Transactional
    public void failRequested(UUID event, String code) {
        blo.failRequested(event, code);
    }
}
