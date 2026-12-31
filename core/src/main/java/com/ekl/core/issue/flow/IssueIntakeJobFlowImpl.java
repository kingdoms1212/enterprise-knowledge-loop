// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S071] 2026-12-28 분류 제안을 로컬 LLM으로: 후보는 Core가 고르고, 모델 대기 중 잠금 없음, 실패하면 규칙 결과로 채우고 수동 확인 표시
// [S108] 2027-01-01 Service의 TransactionTemplate 흐름과 BLO의 모델 호출을 flow로(모델은 flow가 포트로 직접)
package com.ekl.core.issue.flow;

import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.issue.IssueIntakeJobOutcome;
import com.ekl.core.issue.IssueIntakeJobWork;
import com.ekl.core.issue.service.IssueIntakeJobService;
import com.ekl.framework.cluster.ClusterBusyException;
import com.ekl.framework.cluster.ClusterPermits;
import com.ekl.framework.cluster.ClusterSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class IssueIntakeJobFlowImpl implements IssueIntakeJobFlow {
    private static final Logger log = LoggerFactory.getLogger(IssueIntakeJobFlowImpl.class);
    private final IssueIntakeJobService jobs;
    private final ObjectProvider<TriagePort> triage;
    private final ClusterPermits permits;
    private final ClusterSettings settings;

    IssueIntakeJobFlowImpl(IssueIntakeJobService jobs, ObjectProvider<TriagePort> triage, ClusterPermits permits,
                           ClusterSettings settings) {
        this.jobs = jobs;
        this.triage = triage;
        this.permits = permits;
        this.settings = settings;
    }

    @Override
    public boolean processNext() {
        var prepared = jobs.prepare();
        if (prepared.isEmpty()) return false;
        var work = prepared.get().work();
        if (work == null) return true;
        jobs.complete(work, suggest(work));
        return true;
    }

    /** The model's suggestion with no transaction, connection or lock held; a failure becomes the outcome. */
    private IssueIntakeJobOutcome suggest(IssueIntakeJobWork work) {
        var port = triage.getIfAvailable();
        if (port == null) return new IssueIntakeJobOutcome(null, "AI_DISABLED", false);
        if (work.departments().isEmpty()) return new IssueIntakeJobOutcome(null, "NO_DEPARTMENTS", false);
        // The suggestion runs on the generation model, so it takes one of the generation slots counted across servers.
        ClusterPermits.Permit permit;
        try {
            permit = settings.enabled() ? permits.acquire("generation", settings.generation()) : () -> { };
        } catch (ClusterBusyException busy) {
            return new IssueIntakeJobOutcome(null, "GENERATION_BUSY", true);
        }
        try (permit) {
            var body = work.body().length() <= 8000 ? work.body() : work.body().substring(0, 8000);
            var suggestion = port.triage(work.prompt(), work.title(), body, work.departmentChoices(),
                    work.referenceChoices());
            return new IssueIntakeJobOutcome(suggestion, null, false);
        } catch (AiCallFailure failure) {
            return new IssueIntakeJobOutcome(null, failure.getMessage(), failure.retryable());
        } catch (RuntimeException failure) {
            log.warn("triage call failed issue={} reason={}", work.event().aggregateId(), failure.getMessage());
            return new IssueIntakeJobOutcome(null, "AI_CALL_FAILED", true);
        }
    }
}
