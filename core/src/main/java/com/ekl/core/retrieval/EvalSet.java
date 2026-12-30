// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S091] 2026-12-30 표 소유: EvaluationDaoImpl에서 나눔. 평가 묶음(eval.eval_sets) 한 줄
package com.ekl.core.retrieval;

import java.util.UUID;

/** One evaluation set: a task, a split (DEV or HOLDOUT) and its version. System table: no organization column. */
public record EvalSet(UUID id, String task, String split, int version, byte[] fixturesHash) {
}
