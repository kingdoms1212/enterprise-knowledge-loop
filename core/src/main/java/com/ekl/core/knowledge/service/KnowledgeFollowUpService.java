package com.ekl.core.knowledge.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.knowledge.KnowledgeFollowUp;

public interface KnowledgeFollowUpService {
    /** Finds new knowledge candidates. Returns how many were created. */
    int detect();
    List<KnowledgeFollowUp.Candidate> candidates(RequestActor actor);
    KnowledgeFollowUp.Promoted promote(RequestActor actor, UUID id, KnowledgeFollowUp.Promote input);
    CommandResult dismiss(RequestActor actor, UUID id, KnowledgeFollowUp.Dismiss input);
    List<KnowledgeFollowUp.ReviewDue> reviewDue(RequestActor actor);
    CommandResult completeReview(RequestActor actor, UUID knowledge, UUID version, KnowledgeFollowUp.ReviewComplete input);
}
