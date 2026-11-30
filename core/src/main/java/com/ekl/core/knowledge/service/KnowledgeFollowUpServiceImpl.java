package com.ekl.core.knowledge.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.knowledge.KnowledgeFollowUp;
import com.ekl.core.knowledge.blo.KnowledgeFollowUpBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class KnowledgeFollowUpServiceImpl implements KnowledgeFollowUpService {
    private final KnowledgeFollowUpBlo blo;

    KnowledgeFollowUpServiceImpl(KnowledgeFollowUpBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional
    public int detect() {
        return blo.detect();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<KnowledgeFollowUp.Candidate> candidates(RequestActor actor) {
        return blo.candidates(actor);
    }

    @Override
    @Transactional
    public KnowledgeFollowUp.Promoted promote(RequestActor actor, UUID id, KnowledgeFollowUp.Promote input) {
        return blo.promote(actor, id, input);
    }

    @Override
    @Transactional
    public CommandResult dismiss(RequestActor actor, UUID id, KnowledgeFollowUp.Dismiss input) {
        return blo.dismiss(actor, id, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<KnowledgeFollowUp.ReviewDue> reviewDue(RequestActor actor) {
        return blo.reviewDue(actor);
    }

    @Override
    @Transactional
    public CommandResult completeReview(RequestActor actor, UUID knowledge, UUID version,
                                        KnowledgeFollowUp.ReviewComplete input) {
        return blo.completeReview(actor, knowledge, version, input);
    }
}
