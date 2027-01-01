// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S108] 2027-01-01 평가 실행을 DB 단계(시작·대상자·권한 새는 수·마무리)로 나눔, 순서와 모델 호출은 EvaluationRunFlow
package com.ekl.core.retrieval.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.core.retrieval.EvaluationClassifyAnswer;
import com.ekl.core.retrieval.EvaluationItemOutcome;
import com.ekl.core.retrieval.EvaluationRunStart;

public interface EvaluationBlo {
    UUID loadSet(SessionContext session, Evaluation.SetInput input);
    /**
     * Checks the manager, the set and the pipeline and stores a PENDING run row (the eval_runs guard trigger rejects any
     * later change but the one finish, so an interrupted run stays PENDING and never counts as a gate).
     */
    EvaluationRunStart start(SessionContext session, UUID pipeline, Evaluation.RunInput input);

    /** The evaluation subject as a session, empty when the user is no longer active. */
    java.util.Optional<SessionContext> subject(UUID organization, UUID subject);

    /** Retrieved sources the subject cannot read right now, or that the set lists as forbidden for the question. */
    int leaks(SessionContext subject, Evaluation.Item item, java.util.List<com.ekl.core.retrieval.DocumentQuery.Hit> retrieved);

    /** Scores a retrieval or injection run from its questions' outcomes and records the verdict. */
    Evaluation.RunResult finish(EvaluationRunStart start, java.util.List<EvaluationItemOutcome> outcomes);

    /** Scores a CLASSIFY run from the model's answers and records the verdict. */
    Evaluation.RunResult finishClassify(EvaluationRunStart start, java.util.List<EvaluationClassifyAnswer> answers);
    Evaluation.Promoted promote(SessionContext session, UUID feedback, Evaluation.PromoteInput input);
}
