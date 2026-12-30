// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.knowledge.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.knowledge.KnowledgeFollowUp;

public interface KnowledgeFollowUpBlo {
    int detect();
    List<KnowledgeFollowUp.Candidate> candidates(SessionContext session);
    KnowledgeFollowUp.Promoted promote(SessionContext session, UUID id, KnowledgeFollowUp.Promote input);
    CommandResult dismiss(SessionContext session, UUID id, KnowledgeFollowUp.Dismiss input);
    List<KnowledgeFollowUp.ReviewDue> reviewDue(SessionContext session);
    CommandResult completeReview(SessionContext session, UUID knowledge, UUID version, KnowledgeFollowUp.ReviewComplete input);
}
