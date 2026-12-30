// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S091] 2026-12-30 표 소유: EvaluationDaoImpl에서 나눔. 평가 실행(eval.eval_runs) 한 줄
package com.ekl.core.retrieval;

import java.util.UUID;

/** One gate run of a pipeline version against an evaluation set. System table: no organization column. */
public record EvalRun(UUID id, UUID evalSetId, UUID pipelineVersionId, String verdict, Integer aclLeakCount,
                      Boolean securityPassed) {
}
