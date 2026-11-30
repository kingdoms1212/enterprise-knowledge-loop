// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.knowledge;

import com.ekl.core.knowledge.service.IssueKnowledgeService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Creates the knowledge drafts requested by the AI knowledge setting of closed Cases. */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.knowledge-draft.enabled", havingValue = "true", matchIfMissing = true)
public class IssueKnowledgeDraftScheduler {
    private final IssueKnowledgeService drafts;

    IssueKnowledgeDraftScheduler(IssueKnowledgeService drafts) {
        this.drafts = drafts;
    }

    @Scheduled(fixedDelayString = "${ekl.knowledge-draft.poll-ms:2000}")
    void draft() {
        draftNext(drafts);
    }

    /** Each step runs in its own service transaction so a failure is recorded on the outbox event. */
    public static boolean draftNext(IssueKnowledgeService drafts) {
        var request = drafts.nextRequested().orElse(null);
        if (request == null) return false;
        try {
            drafts.draftRequested(request);
        } catch (RuntimeException failure) {
            drafts.failRequested(request.event(), failure instanceof ResponseStatusException status
                    ? "HTTP_" + status.getStatusCode().value() : failure.getMessage());
        }
        return true;
    }
}
