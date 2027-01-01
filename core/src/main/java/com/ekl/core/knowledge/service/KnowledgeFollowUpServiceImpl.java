// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.core.knowledge.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.knowledge.KnowledgeFollowUp;
import com.ekl.core.knowledge.blo.KnowledgeFollowUpBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class KnowledgeFollowUpServiceImpl implements KnowledgeFollowUpService {
    private final CurrentSession sessions;
    private final KnowledgeFollowUpBlo blo;

    KnowledgeFollowUpServiceImpl(KnowledgeFollowUpBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    public int detect() {
        return blo.detect();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<KnowledgeFollowUp.Candidate> candidates(RequestActor actor) {
        return blo.candidates(sessions.current(actor));
    }

    @Override
    public KnowledgeFollowUp.Promoted promote(RequestActor actor, UUID id, KnowledgeFollowUp.Promote input) {
        return blo.promote(sessions.current(actor), id, input);
    }

    @Override
    public CommandResult dismiss(RequestActor actor, UUID id, KnowledgeFollowUp.Dismiss input) {
        return blo.dismiss(sessions.current(actor), id, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<KnowledgeFollowUp.ReviewDue> reviewDue(RequestActor actor) {
        return blo.reviewDue(sessions.current(actor));
    }

    @Override
    public CommandResult completeReview(RequestActor actor, UUID knowledge, UUID version,
                                        KnowledgeFollowUp.ReviewComplete input) {
        return blo.completeReview(sessions.current(actor), knowledge, version, input);
    }
}
