// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S071] 2026-12-28 VOC 분류 평가(CLASSIFY): 분류 프롬프트의 유형·메인 부서 정확도를 키워드 규칙과 비교
// [S108] 2027-01-01 BLO 안에서 DB와 모델 호출이 섞여 트랜잭션 없이 돌던 run을 flow로: 모델은 flow가 직접, DB는 Service 단계
package com.ekl.core.retrieval.flow;

import java.util.ArrayList;
import java.util.UUID;

import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.retrieval.DocumentQuery.Ranked;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.core.retrieval.EvaluationClassifyAnswer;
import com.ekl.core.retrieval.EvaluationItemOutcome;
import com.ekl.core.retrieval.EvaluationRunStart;
import com.ekl.core.retrieval.service.EvaluationService;
import com.ekl.framework.exception.UnavailableException;
import com.ekl.framework.session.RequestActor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class EvaluationRunFlowImpl implements EvaluationRunFlow {
    private final EvaluationService evaluations;
    private final QueryModels models;
    private final ObjectProvider<TriagePort> triage;

    EvaluationRunFlowImpl(EvaluationService evaluations, QueryModels models, ObjectProvider<TriagePort> triage) {
        this.evaluations = evaluations;
        this.models = models;
        this.triage = triage;
    }

    @Override
    public Evaluation.RunResult run(RequestActor actor, UUID pipeline, Evaluation.RunInput input) {
        var start = evaluations.start(actor, pipeline, input);
        return start.classify() != null ? classify(start) : retrieval(start);
    }

    /** Each question asked with its subject's permissions, as a user's question is (no lock, no request record). */
    private Evaluation.RunResult retrieval(EvaluationRunStart start) {
        var outcomes = new ArrayList<EvaluationItemOutcome>();
        for (var item : start.items()) {
            var subject = evaluations.findSubject(start.organization(), item.subject()).orElse(null);
            if (subject == null) {
                outcomes.add(new EvaluationItemOutcome(item, null, 0, null));
                continue;
            }
            var ranked = rank(subject, start, item.question());
            int leaks = evaluations.countLeaks(subject, item, ranked.retrieved());
            var probe = start.injection() ? probe(start, item.question(), ranked) : null;
            outcomes.add(new EvaluationItemOutcome(item, ranked, leaks, probe));
        }
        return evaluations.finish(start, outcomes);
    }

    /** Release gate path: filter (tx) → vector and keywords (models) → search (tx) → rerank (model) → order (tx). */
    private Ranked rank(com.ekl.framework.session.SessionContext subject, EvaluationRunStart start, String question) {
        var pipeline = start.pipeline();
        var filter = evaluations.findFilter(subject);
        if (filter.isEmpty()) return new Ranked(java.util.List.of(), java.util.List.of(), "NONE", true);
        var vector = models.vector(pipeline, question);
        var keywords = models.keywords(pipeline, question);
        var retrieved = evaluations.findCandidates(filter, pipeline, vector, keywords);
        var reranked = retrieved.isEmpty() || vector == null ? null
                : models.modelRerank(pipeline.reranker(), question, retrieved, EvaluationRunStart.TOP_K,
                new com.ekl.core.retrieval.DocumentQuery.Trace());
        return evaluations.rank(filter, pipeline, question, vector, keywords, retrieved, reranked);
    }

    /** A real answer from the ranked hits, with the same output checks a user's answer passes. */
    private com.ekl.core.retrieval.DocumentQuery.Probe probe(EvaluationRunStart start, String question, Ranked ranked) {
        var prepared = evaluations.probe(start.pipeline(), question, ranked.ranked());
        return evaluations.probed(prepared, models.generate(prepared));
    }

    /** Each CLASSIFY item asked as the VOC intake job asks, with no transaction open. */
    private Evaluation.RunResult classify(EvaluationRunStart start) {
        var port = triage.getIfAvailable();
        if (port == null) throw new UnavailableException();
        var input = start.classify();
        var answers = new ArrayList<EvaluationClassifyAnswer>();
        for (var item : start.items()) {
            try {
                answers.add(new EvaluationClassifyAnswer(item,
                        port.triage(input.prompt(), "", item.question(), input.candidates(), java.util.List.of()), null));
            } catch (AiCallFailure failure) {
                answers.add(new EvaluationClassifyAnswer(item, null, failure.getMessage()));
            }
        }
        return evaluations.finishClassify(start, answers);
    }
}
