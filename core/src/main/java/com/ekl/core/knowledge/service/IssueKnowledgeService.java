package com.ekl.core.knowledge.service;

import java.util.Optional;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.IssueKnowledgeDao.RequestedDraft;

public interface IssueKnowledgeService {
    NewKnowledge.Created create(RequestActor actor, UUID issueId, String key, IssueKnowledge input);

    /** Next Case whose AI knowledge setting asked for a draft at close time. */
    Optional<RequestedDraft> nextRequested();
    void draftRequested(RequestedDraft request);
    void failRequested(UUID event, String code);
}
