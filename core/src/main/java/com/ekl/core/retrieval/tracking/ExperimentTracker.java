// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S067] 2026-12-20 Airflow·MLflow 연결 자리(배치 작업·실험 기록 인터페이스와 설정값)
package com.ekl.core.retrieval.tracking;

import java.util.Map;
import java.util.UUID;

/**
 * Where finished evaluation runs are also recorded for trend comparison (MLflow). The verdict of record stays in
 * {@code eval.eval_runs}: a tracker that fails must never change it. Only numbers and configuration names are passed,
 * never question, document or answer text, and no person (docs/local-llm/llm-security-strategy.md rule 6).
 */
public interface ExperimentTracker {

    void recordEvaluation(EvaluationRecord record);

    /**
     * @param experiment evaluation set name and version, such as {@code demo-holdout-v1@2}
     * @param metrics    numbers only (recall_at_20, hit_at_5, mrr_at_5, acl_leaks, ...)
     * @param tags       configuration names (pipeline, models) and the verdict
     */
    record EvaluationRecord(UUID run, String experiment, Map<String, Double> metrics, Map<String, String> tags) {
    }
}
