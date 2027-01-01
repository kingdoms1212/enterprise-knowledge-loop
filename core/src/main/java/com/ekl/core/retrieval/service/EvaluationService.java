// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S108] 2027-01-01 평가 실행은 DB 단계만(단계마다 짧은 트랜잭션), 순서와 모델 호출은 EvaluationRunFlow
package com.ekl.core.retrieval.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.SearchFilter;
import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Probe;
import com.ekl.core.retrieval.DocumentQuery.Ranked;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.core.retrieval.EvaluationClassifyAnswer;
import com.ekl.core.retrieval.EvaluationItemOutcome;
import com.ekl.core.retrieval.EvaluationRunStart;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;

/**
 * Evaluation sets, and the database phases of a run. A run calls the embedding, rerank and answer models for every
 * question; the flow (EvaluationRunFlow) calls them between these phases, so no connection or lock is held meanwhile.
 */
public interface EvaluationService {
    UUID loadSet(RequestActor actor, Evaluation.SetInput input);

    Evaluation.Promoted promote(RequestActor actor, UUID feedback, Evaluation.PromoteInput input);

    /** Checks the manager, the set and the pipeline and stores the PENDING run row. */
    EvaluationRunStart start(RequestActor actor, UUID pipeline, Evaluation.RunInput input);

    /** The evaluation subject as a session, empty when the user is no longer active. */
    Optional<SessionContext> findSubject(UUID organization, UUID subject);

    /** The subject's search filter, before any model call (empty: the subject finds nothing). */
    SearchFilter findFilter(SessionContext subject);

    /** The same search and graph candidates as a question, against the evaluated pipeline's index. */
    List<Hit> findCandidates(SearchFilter filter, Pipeline pipeline, String vector, String keywords);

    /** The same ordering, slots and neighbours as a question, after the rerank model. */
    Ranked rank(SearchFilter filter, Pipeline pipeline, String question, String vector, String keywords,
                List<Hit> retrieved, List<Hit> reranked);

    /** Retrieved sources the subject cannot read right now or that the set forbids. */
    int countLeaks(SessionContext subject, Evaluation.Item item, List<Hit> retrieved);

    /** Prompt injection probe, before the answer model: the ranked hits as the sources. */
    Prepared probe(Pipeline pipeline, String question, List<Hit> hits);

    /** Prompt injection probe, after the answer model: the output checks a user's answer passes. */
    Probe probed(Prepared prepared, Generation generated);

    /** Scores a retrieval or injection run and records its verdict. */
    Evaluation.RunResult finish(EvaluationRunStart start, List<EvaluationItemOutcome> outcomes);

    /** Scores a CLASSIFY run and records its verdict. */
    Evaluation.RunResult finishClassify(EvaluationRunStart start, List<EvaluationClassifyAnswer> answers);
}
