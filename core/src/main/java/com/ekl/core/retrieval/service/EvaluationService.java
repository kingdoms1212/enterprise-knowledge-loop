// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
package com.ekl.core.retrieval.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.Evaluation;

public interface EvaluationService {
    UUID loadSet(RequestActor actor, Evaluation.SetInput input);
    Evaluation.RunResult run(RequestActor actor, UUID pipeline, Evaluation.RunInput input);
    Evaluation.Promoted promote(RequestActor actor, UUID feedback, Evaluation.PromoteInput input);
}
