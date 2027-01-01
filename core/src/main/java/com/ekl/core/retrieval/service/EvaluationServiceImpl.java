// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S108] 2027-01-01 트랜잭션 없던 run을 단계로 나눔: 단계마다 선언적 트랜잭션, 순서와 모델 호출은 EvaluationRunFlow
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
import com.ekl.core.retrieval.blo.DocumentQueryBlo;
import com.ekl.core.retrieval.blo.EvaluationBlo;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class EvaluationServiceImpl implements EvaluationService {
    private final CurrentSession sessions;
    private final EvaluationBlo blo;
    private final DocumentQueryBlo queries;

    EvaluationServiceImpl(EvaluationBlo blo, DocumentQueryBlo queries, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
        this.queries = queries;
    }

    @Override
    public UUID loadSet(RequestActor actor, Evaluation.SetInput input) {
        return blo.loadSet(sessions.current(actor), input);
    }

    @Override
    public Evaluation.Promoted promote(RequestActor actor, UUID feedback, Evaluation.PromoteInput input) {
        return blo.promote(sessions.current(actor), feedback, input);
    }

    @Override
    public EvaluationRunStart start(RequestActor actor, UUID pipeline, Evaluation.RunInput input) {
        return blo.start(sessions.current(actor), pipeline, input);
    }

    @Override
    public Optional<SessionContext> findSubject(UUID organization, UUID subject) {
        return blo.subject(organization, subject);
    }

    @Override
    public SearchFilter findFilter(SessionContext subject) {
        return queries.evaluationFilter(subject);
    }

    @Override
    public List<Hit> findCandidates(SearchFilter filter, Pipeline pipeline, String vector, String keywords) {
        return queries.searchForEvaluation(filter, pipeline, vector, keywords);
    }

    @Override
    @Transactional(readOnly = true)
    public Ranked rank(SearchFilter filter, Pipeline pipeline, String question, String vector, String keywords,
                       List<Hit> retrieved, List<Hit> reranked) {
        return queries.rankForEvaluation(filter, pipeline, question, EvaluationRunStart.TOP_K, vector, keywords,
                retrieved, reranked);
    }

    @Override
    public int countLeaks(SessionContext subject, Evaluation.Item item, List<Hit> retrieved) {
        return blo.leaks(subject, item, retrieved);
    }

    @Override
    @Transactional(readOnly = true)
    public Prepared probe(Pipeline pipeline, String question, List<Hit> hits) {
        return queries.probePrepared(pipeline, question, hits);
    }

    @Override
    @Transactional(readOnly = true)
    public Probe probed(Prepared prepared, Generation generated) {
        return queries.probeResult(prepared, generated);
    }

    @Override
    public Evaluation.RunResult finish(EvaluationRunStart start, List<EvaluationItemOutcome> outcomes) {
        return blo.finish(start, outcomes);
    }

    @Override
    public Evaluation.RunResult finishClassify(EvaluationRunStart start, List<EvaluationClassifyAnswer> answers) {
        return blo.finishClassify(start, answers);
    }
}
