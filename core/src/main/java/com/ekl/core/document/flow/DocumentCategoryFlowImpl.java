// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서를 올리고 파싱이 끝나면 로컬 LLM이 성격을 제안
// [S108] 2027-01-01 스케줄러와 BLO에서 흐름과 모델 호출을 옮김(모델은 flow가 포트로 직접, 답 검사는 저장 단계에서)
package com.ekl.core.document.flow;

import java.time.Duration;

import com.ekl.core.ai.DocumentCategoryPort;
import com.ekl.core.document.DocumentCategory;
import com.ekl.core.document.service.DocumentCategoryService;
import com.ekl.core.job.RevisionClaims;
import com.ekl.framework.cluster.ClusterBusyException;
import com.ekl.framework.cluster.ClusterMarks;
import com.ekl.framework.cluster.ClusterPermits;
import com.ekl.framework.cluster.ClusterSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class DocumentCategoryFlowImpl implements DocumentCategoryFlow {
    private static final Logger log = LoggerFactory.getLogger(DocumentCategoryFlowImpl.class);
    private static final Duration BACKOFF = Duration.ofMinutes(5);
    private static final Duration LEASE = Duration.ofMinutes(5);
    private final DocumentCategoryService categories;
    private final ObjectProvider<DocumentCategoryPort> port;
    private final String prompt;
    private final RevisionClaims claims;
    private final ClusterPermits permits;
    private final ClusterSettings settings;

    DocumentCategoryFlowImpl(DocumentCategoryService categories, ObjectProvider<DocumentCategoryPort> port,
                             @Value("${ekl.document-category.prompt:document-category-v1}") String prompt,
                             ClusterMarks marks, ClusterPermits permits, ClusterSettings settings) {
        this.categories = categories;
        this.port = port;
        this.prompt = prompt;
        this.claims = new RevisionClaims(marks, "category", LEASE);
        this.permits = permits;
        this.settings = settings;
    }

    @Override
    public boolean runNext() {
        var next = claims.next(categories::next, job -> job.version());
        if (next.isEmpty()) return false;
        var job = next.get();
        // The suggestion runs on the generation model, so it takes one of the generation slots counted across
        // servers (only with clustering on). No free slot: try later.
        ClusterPermits.Permit permit;
        try {
            permit = settings.enabled() ? permits.acquire("generation", settings.generation()) : () -> { };
        } catch (ClusterBusyException busy) {
            claims.release(job.version());
            return true;
        }
        try (permit) {
            var suggestion = suggest(job);
            categories.store(job, suggestion);
            claims.done(job.version());
            log.info("document category suggested version={} category={} flags={}", job.version(),
                    suggestion.category(), suggestion.flags());
        } catch (RuntimeException failure) {
            claims.failed(job.version(), BACKOFF);
            log.warn("document category failed version={} reason={}", job.version(), failure.getMessage());
        }
        return true;
    }

    @Override
    public DocumentCategoryPort.CategorySuggestion suggest(DocumentCategory.Job job) {
        var suggester = port.getIfAvailable();
        if (suggester == null) throw new IllegalStateException("AI_UNAVAILABLE");
        return suggester.suggest(prompt, job.title(), job.text());
    }
}
