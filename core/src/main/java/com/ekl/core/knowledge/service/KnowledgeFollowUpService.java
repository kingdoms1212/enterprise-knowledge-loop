// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
package com.ekl.core.knowledge.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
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
