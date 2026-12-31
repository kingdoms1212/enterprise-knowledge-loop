// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.job.controller;

import com.ekl.core.job.JobOperations;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class JobConverter {
    private JobConverter() {
    }

    static JobOperationsDashboardResponse response(JobOperations.Dashboard m) {
        if (m == null) return null;
        return new JobOperationsDashboardResponse(
                Convert.list(m.jobs(), x0 -> response(x0)),
                Convert.list(m.distributions(), x0 -> response(x0)),
                m.canRetry());
    }

    static JobOperationsDistributionResponse response(JobOperations.Distribution m) {
        if (m == null) return null;
        return new JobOperationsDistributionResponse(
                m.id(),
                m.version(),
                m.state(),
                m.trigger(),
                m.delivered(),
                m.failed(),
                m.acknowledged(),
                m.createdAt());
    }

    static JobOperationsJobResponse response(JobOperations.Job m) {
        if (m == null) return null;
        return new JobOperationsJobResponse(
                m.id(),
                m.resourceId(),
                m.resourceType(),
                m.event(),
                m.state(),
                m.attempts(),
                m.error(),
                m.createdAt(),
                m.version(),
                m.aggregateType());
    }

    static JobOperations.Retry model(JobOperationsRetryRequest r) {
        if (r == null) return null;
        return new JobOperations.Retry(
                r.reason());
    }
}
