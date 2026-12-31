// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S073] 2026-12-28 AI 초안 원안: 모델 호출은 트랜잭션 밖, AI 원안과 사람 수정본 분리, 실패 시 재시도·틀 초안
// [S108] 2027-01-01 Service의 TransactionTemplate 흐름과 BLO의 모델 호출을 flow로(모델은 flow가 포트로 직접)
package com.ekl.core.knowledge.flow;

import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.KnowledgeDraftPort;
import com.ekl.core.knowledge.IssueKnowledgeDraftOutcome;
import com.ekl.core.knowledge.IssueKnowledgeDraftWork;
import com.ekl.core.knowledge.service.IssueKnowledgeService;
import com.ekl.framework.cluster.ClusterBusyException;
import com.ekl.framework.cluster.ClusterPermits;
import com.ekl.framework.cluster.ClusterSettings;
import com.ekl.framework.exception.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class IssueKnowledgeDraftFlowImpl implements IssueKnowledgeDraftFlow {
    private static final Logger log = LoggerFactory.getLogger(IssueKnowledgeDraftFlowImpl.class);
    private final IssueKnowledgeService drafts;
    private final ObjectProvider<KnowledgeDraftPort> model;
    private final ClusterPermits permits;
    private final ClusterSettings settings;

    IssueKnowledgeDraftFlowImpl(IssueKnowledgeService drafts, ObjectProvider<KnowledgeDraftPort> model,
                                ClusterPermits permits, ClusterSettings settings) {
        this.drafts = drafts;
        this.model = model;
        this.permits = permits;
        this.settings = settings;
    }

    /** A failure in a step rolls that step back and is recorded on the outbox event, which keeps its claim. */
    @Override
    public boolean processNext() {
        var request = drafts.nextRequested().orElse(null);
        if (request == null) return false;
        try {
            var work = drafts.prepareRequested(request);
            if (work != null) drafts.completeRequested(work, generate(work));
        } catch (RuntimeException failure) {
            var code = failure instanceof BusinessException status
                    ? "HTTP_" + status.status() : failure.getMessage();
            drafts.failRequested(request.event(), code);
        }
        return true;
    }

    /** Asks the model for the draft. No transaction, connection or lock is held while it answers. */
    private IssueKnowledgeDraftOutcome generate(IssueKnowledgeDraftWork work) {
        var port = model.getIfAvailable();
        if (port == null) return new IssueKnowledgeDraftOutcome(null, "AI_DISABLED", false);
        // The draft runs on the generation model, so it takes one of the generation slots counted across servers.
        ClusterPermits.Permit permit;
        try {
            permit = settings.enabled() ? permits.acquire("generation", settings.generation()) : () -> { };
        } catch (ClusterBusyException busy) {
            return new IssueKnowledgeDraftOutcome(null, "GENERATION_BUSY", true);
        }
        try (permit) {
            return new IssueKnowledgeDraftOutcome(port.draft(work.prompt(), work.material()), null, false);
        } catch (AiCallFailure failure) {
            return new IssueKnowledgeDraftOutcome(null, failure.getMessage(), failure.retryable());
        } catch (RuntimeException failure) {
            log.warn("knowledge draft call failed issue={} reason={}", work.issue(), failure.getMessage());
            return new IssueKnowledgeDraftOutcome(null, "AI_CALL_FAILED", true);
        }
    }
}
