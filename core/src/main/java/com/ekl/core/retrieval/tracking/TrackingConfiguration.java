// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S067] 2026-12-20 Airflow·MLflow 연결 자리(배치 작업·실험 기록 인터페이스와 설정값)
package com.ekl.core.retrieval.tracking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Off by default: evaluation runs are recorded only in the database. The MLflow client is the next step, so turning
 * {@code ekl.mlflow.enabled} on stops startup instead of silently recording nothing.
 */
@Configuration(proxyBeanMethods = false)
class TrackingConfiguration {
    private static final Logger log = LoggerFactory.getLogger(TrackingConfiguration.class);

    @Bean
    ExperimentTracker experimentTracker(@Value("${ekl.mlflow.enabled:false}") boolean enabled,
                                        @Value("${ekl.mlflow.tracking-uri:}") String trackingUri) {
        if (enabled) {
            throw new IllegalStateException("ekl.mlflow: the MLflow client is not built yet; keep ekl.mlflow.enabled=false"
                    + (trackingUri.isBlank() ? " (ekl.mlflow.tracking-uri is also empty)" : ""));
        }
        log.info("experiment tracking off: evaluation runs are recorded in eval.eval_runs only");
        return record -> { };
    }
}
