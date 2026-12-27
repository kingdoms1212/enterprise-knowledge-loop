// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
// [S070] 2026-12-26 서버끼리 같은 개정을 겹쳐 처리하지 않게 처리 중 표시, 실패 쉬기 목록을 클러스터로
package com.ekl.core.job;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.ekl.core.job.service.GraphExtractionService;
import com.ekl.framework.cluster.ClusterMarks;
import com.ekl.framework.cluster.ClusterBusyException;
import com.ekl.framework.cluster.ClusterPermits;
import com.ekl.framework.cluster.ClusterSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Builds the knowledge graph from published, indexed sources one revision at a time. Until a revision has a graph,
 * search simply finds no graph neighbours for it. A failing revision is skipped for a while.
 */
@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class GraphExtractionScheduler {
    private static final Logger log = LoggerFactory.getLogger(GraphExtractionScheduler.class);
    private static final Duration BACKOFF = Duration.ofMinutes(5);
    private final GraphExtractionService graphs;
    private static final Duration LEASE = Duration.ofMinutes(10);
    private final RevisionClaims claims;
    private final ClusterPermits permits;
    private final ClusterSettings settings;

    GraphExtractionScheduler(GraphExtractionService graphs, ClusterMarks marks, ClusterPermits permits,
                             ClusterSettings settings) {
        this.graphs = graphs;
        this.claims = new RevisionClaims(marks, "graph", LEASE);
        this.permits = permits;
        this.settings = settings;
    }

    @Scheduled(fixedDelayString = "${ekl.ai.graph-poll-ms:5000}")
    public void poll() {
        claims.next(graphs::next, job -> job.revision()).ifPresent(job -> {
            // Extraction runs on the generation model, so it takes one of the generation slots counted across servers
            // (only with clustering on; one server leaves the count to the AI service). No free slot: try later.
            ClusterPermits.Permit permit;
            try {
                permit = settings.enabled() ? permits.acquire("generation", settings.generation()) : () -> { };
            } catch (ClusterBusyException busy) {
                claims.release(job.revision());
                return;
            }
            try (permit) {
                var graph = graphs.extract(job);
                graphs.complete(job, graph);
                claims.done(job.revision());
                log.info("graph extracted revision={} entities={} relations={}", job.revision(),
                        graph.entities().size(), graph.relations().size());
            } catch (RuntimeException failure) {
                claims.failed(job.revision(), BACKOFF);
                log.warn("graph extraction failed revision={} reason={}", job.revision(), failure.getMessage());
            }
        });
    }
}
