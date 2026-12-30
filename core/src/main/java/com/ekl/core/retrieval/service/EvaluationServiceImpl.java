// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.retrieval.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.core.retrieval.blo.EvaluationBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class EvaluationServiceImpl implements EvaluationService {
    private final CurrentSession sessions;
    private final EvaluationBlo blo;

    EvaluationServiceImpl(EvaluationBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional
    public UUID loadSet(RequestActor actor, Evaluation.SetInput input) {
        return blo.loadSet(sessions.current(actor), input);
    }

    /**
     * Not one transaction on purpose: a run calls the embedding and rerank models for every question, and no
     * connection or lock should be held meanwhile. The run row is written PENDING first and finalized once (the
     * eval_runs guard trigger rejects any later change), so an interrupted run stays PENDING and never counts as a gate.
     */
    @Override
    @Transactional
    public Evaluation.Promoted promote(RequestActor actor, UUID feedback, Evaluation.PromoteInput input) {
        return blo.promote(sessions.current(actor), feedback, input);
    }

    @Override
    public Evaluation.RunResult run(RequestActor actor, UUID pipeline, Evaluation.RunInput input) {
        return blo.run(sessions.current(actor), pipeline, input);
    }
}
