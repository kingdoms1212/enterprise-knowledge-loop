// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S067] 2026-12-20 Airflow·MLflow 연결 자리(배치 작업·실험 기록 인터페이스와 설정값)
package com.ekl.framework.batch;

/**
 * A periodic job with a stable name. Core's own scheduler runs it by default; with {@code ekl.batch.scheduler=airflow}
 * Airflow decides when (review/automation/airflow-mlflow-structure-2026-12-20.md) and Core only runs it, so business
 * rules, locks and permissions never leave Core.
 */
public interface BatchJob {

    /** Stable name Airflow DAGs use, such as {@code no-reader-check}. */
    String name();

    /** Runs once and returns how many items it handled. Safe to run twice in a row. */
    int run();
}
