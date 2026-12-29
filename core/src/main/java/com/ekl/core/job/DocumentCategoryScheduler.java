// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서를 올리고 파싱이 끝나면 로컬 LLM이 성격을 제안
package com.ekl.core.job;

import java.time.Duration;

import com.ekl.core.document.service.DocumentCategoryService;
import com.ekl.framework.cluster.ClusterBusyException;
import com.ekl.framework.cluster.ClusterMarks;
import com.ekl.framework.cluster.ClusterPermits;
import com.ekl.framework.cluster.ClusterSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Suggests a category for each parsed current document version, one at a time, like graph extraction. Until a version
 * has a suggestion the document page shows none; a person can confirm a category without one. A failing version is
 * skipped for a while.
 */
@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class DocumentCategoryScheduler {
    private static final Logger log = LoggerFactory.getLogger(DocumentCategoryScheduler.class);
    private static final Duration BACKOFF = Duration.ofMinutes(5);
    private static final Duration LEASE = Duration.ofMinutes(5);
    private final DocumentCategoryService categories;
    private final RevisionClaims claims;
    private final ClusterPermits permits;
    private final ClusterSettings settings;

    DocumentCategoryScheduler(DocumentCategoryService categories, ClusterMarks marks, ClusterPermits permits,
                              ClusterSettings settings) {
        this.categories = categories;
        this.claims = new RevisionClaims(marks, "category", LEASE);
        this.permits = permits;
        this.settings = settings;
    }

    @Scheduled(fixedDelayString = "${ekl.document-category.poll-ms:5000}")
    public void poll() {
        claims.next(categories::next, job -> job.version()).ifPresent(job -> {
            // The suggestion runs on the generation model, so it takes one of the generation slots counted across
            // servers (only with clustering on). No free slot: try later.
            ClusterPermits.Permit permit;
            try {
                permit = settings.enabled() ? permits.acquire("generation", settings.generation()) : () -> { };
            } catch (ClusterBusyException busy) {
                claims.release(job.version());
                return;
            }
            try (permit) {
                var suggestion = categories.suggest(job);
                categories.store(job, suggestion);
                claims.done(job.version());
                log.info("document category suggested version={} category={} flags={}", job.version(),
                        suggestion.category(), suggestion.flags());
            } catch (RuntimeException failure) {
                claims.failed(job.version(), BACKOFF);
                log.warn("document category failed version={} reason={}", job.version(), failure.getMessage());
            }
        });
    }
}
