package com.ekl.core.knowledge;

import com.ekl.core.knowledge.service.CaseKnowledgeService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Creates the knowledge drafts requested by the AI knowledge setting of closed Cases. */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.knowledge-draft.enabled", havingValue = "true", matchIfMissing = true)
public class CaseKnowledgeDraftScheduler {
    private final CaseKnowledgeService drafts;

    CaseKnowledgeDraftScheduler(CaseKnowledgeService drafts) {
        this.drafts = drafts;
    }

    @Scheduled(fixedDelayString = "${ekl.knowledge-draft.poll-ms:2000}")
    void draft() {
        draftNext(drafts);
    }

    /** Each step runs in its own service transaction so a failure is recorded on the outbox event. */
    public static boolean draftNext(CaseKnowledgeService drafts) {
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
