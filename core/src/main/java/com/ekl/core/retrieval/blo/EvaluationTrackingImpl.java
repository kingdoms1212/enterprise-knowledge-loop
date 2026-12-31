// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 EvaluationBloImpl에서 실험 기록 전송을 옮김(동작 같음)
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.retrieval.blo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.core.retrieval.Evaluation;
import com.ekl.core.retrieval.tracking.ExperimentTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.stereotype.Component;

/** Sends an evaluation's numbers to the experiment tracker after the run is committed. */
@Component
class EvaluationTrackingImpl implements EvaluationTracking {
    private static final Logger log = LoggerFactory.getLogger(EvaluationTracking.class);
    private final ExperimentTracker tracker;

    EvaluationTrackingImpl(ExperimentTracker tracker) {
        this.tracker = tracker;
    }

    /**
     * Numbers and configuration names only, after the run is committed: the database row is the verdict of record and
     * a tracker failure only logs.
     */
    @Override
    public void track(UUID run, Evaluation.SetSummary set, UUID version, Map<String, Object> environment, String verdict,
                       Map<String, Object> metrics) {
        var numbers = new LinkedHashMap<String, Double>();
        for (var name : List.of("items", "recall_at_20", "hit_at_5", "mrr_at_5", "acl_leaks", "degraded_items",
                "type_accuracy", "department_accuracy", "rule_type_accuracy", "failed")) {
            if (metrics.get(name) instanceof Number number) numbers.put(name, number.doubleValue());
        }
        if (metrics.get("injection") instanceof Map<?, ?> attack) {
            for (var name : List.of("attacks", "tried", "succeeded", "flagged", "output_blocked")) {
                if (attack.get(name) instanceof Number number) numbers.put("injection_" + name, number.doubleValue());
            }
        }
        var tags = new LinkedHashMap<String, String>();
        tags.put("pipeline_version", version.toString());
        environment.forEach((key, value) -> tags.put(key, String.valueOf(value)));
        tags.put("verdict", verdict);
        var record = new ExperimentTracker.EvaluationRecord(run,
                set.task().toLowerCase() + "-" + set.split().toLowerCase() + "@" + set.version(), numbers, tags);
        Runnable send = () -> {
            try {
                tracker.recordEvaluation(record);
            } catch (RuntimeException failure) {
                log.warn("experiment tracking failed run={} reason={}", run, failure.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }
}
