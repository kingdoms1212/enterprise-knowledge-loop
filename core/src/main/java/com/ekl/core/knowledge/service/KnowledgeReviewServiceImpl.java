// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S018] 2026-11-29 지식 상신 회수
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession), 잠금은 CommandBlo로
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.core.knowledge.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.knowledge.KnowledgeReview;
import com.ekl.core.knowledge.blo.KnowledgeReviewBlo;
import org.springframework.stereotype.Service;

@Service
class KnowledgeReviewServiceImpl implements KnowledgeReviewService {
    private final CurrentSession sessions;
    private final CommandBlo commands;
    private final KnowledgeReviewBlo review;

    KnowledgeReviewServiceImpl(CurrentSession sessions, CommandBlo commands, KnowledgeReviewBlo review) {
        this.sessions = sessions;
        this.commands = commands;
        this.review = review;
    }

    @Override
    public KnowledgeReview.LinePreview linePreview(RequestActor actor, UUID knowledge, UUID version) {
        return review.linePreview(sessions.current(actor), knowledge, version);
    }

    @Override
    public UUID submit(RequestActor actor, UUID knowledge, UUID version, KnowledgeReview.Submit input) {
        return review.submit(lock(actor), knowledge, version, input);
    }

    @Override
    public long withdraw(RequestActor actor, UUID knowledge, UUID version, KnowledgeReview.Submit input) {
        return review.withdraw(lock(actor), knowledge, version, input);
    }

    @Override
    public CommandResult decide(RequestActor actor, UUID step, String key, KnowledgeReview.Decision input) {
        return review.decide(lock(actor), step, key, input);
    }

    private SessionContext lock(RequestActor actor) {
        var initial = actor.context() == null ? sessions.current(actor) : actor.context();
        commands.lockOrganization(initial.organizationId());
        return sessions.current(actor);
    }
}
