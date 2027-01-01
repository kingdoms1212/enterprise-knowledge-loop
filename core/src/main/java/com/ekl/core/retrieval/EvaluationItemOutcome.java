// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 평가 질문 하나의 결과(검색·권한 새는 수·주입 시험 답), flow가 모아 마무리 단계에 넘김
package com.ekl.core.retrieval;

/**
 * One retrieval question of a run. {@code ranked} is null when the subject is no longer active; {@code probe} is set
 * only in an INJECTION run.
 */
public record EvaluationItemOutcome(Evaluation.Item item, DocumentQuery.Ranked ranked, int leaks,
                                    DocumentQuery.Probe probe) {
}
