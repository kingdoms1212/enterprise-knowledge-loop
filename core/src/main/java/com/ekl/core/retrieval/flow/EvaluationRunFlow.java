// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 평가 실행(시작 → 질문마다 검색 단계와 모델 호출 → 마무리), 단계마다 Service
package com.ekl.core.retrieval.flow;

import java.util.UUID;

import com.ekl.core.retrieval.Evaluation;
import com.ekl.framework.session.RequestActor;

/** One release-gate run: no transaction here; each database phase is its own EvaluationService call. */
public interface EvaluationRunFlow {
    /**
     * Runs the set against the index the pipeline version built. The run row is written PENDING first and finalized
     * once (the eval_runs guard trigger rejects any later change), so an interrupted run stays PENDING and never counts
     * as a gate.
     */
    Evaluation.RunResult run(RequestActor actor, UUID pipeline, Evaluation.RunInput input);
}
