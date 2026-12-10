// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
package com.ekl.core.job;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.core.job.service.GraphExtractionService;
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
    private final Map<UUID, Instant> failed = new LinkedHashMap<>();

    GraphExtractionScheduler(GraphExtractionService graphs) {
        this.graphs = graphs;
    }

    @Scheduled(fixedDelayString = "${ekl.ai.graph-poll-ms:5000}")
    public void poll() {
        var now = Instant.now();
        failed.values().removeIf(until -> until.isBefore(now));
        List<UUID> skipped = List.copyOf(failed.keySet());
        graphs.next(skipped).ifPresent(job -> {
            try {
                var graph = graphs.extract(job);
                graphs.complete(job, graph);
                log.info("graph extracted revision={} entities={} relations={}", job.revision(),
                        graph.entities().size(), graph.relations().size());
            } catch (RuntimeException failure) {
                failed.put(job.revision(), now.plus(BACKOFF));
                log.warn("graph extraction failed revision={} reason={}", job.revision(), failure.getMessage());
            }
        });
    }
}
