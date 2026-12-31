// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
// [S070] 2026-12-26 서버끼리 같은 개정을 겹쳐 처리하지 않게 처리 중 표시, 실패 쉬기 목록을 클러스터로
// [S108] 2027-01-01 스케줄러에서 흐름을 옮김: 모델 호출은 flow가 포트로 직접, 모델 답 검사는 Service 저장 단계에서
package com.ekl.core.job.flow;

import java.time.Duration;
import java.util.List;

import com.ekl.core.ai.GraphExtractionPort;
import com.ekl.core.ai.GraphExtractionPort.ExtractedGraph;
import com.ekl.core.job.GraphExtractionJob;
import com.ekl.core.job.RevisionClaims;
import com.ekl.core.job.service.GraphExtractionService;
import com.ekl.framework.cluster.ClusterBusyException;
import com.ekl.framework.cluster.ClusterMarks;
import com.ekl.framework.cluster.ClusterPermits;
import com.ekl.framework.cluster.ClusterSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class GraphExtractionFlowImpl implements GraphExtractionFlow {
    private static final Logger log = LoggerFactory.getLogger(GraphExtractionFlowImpl.class);
    private static final Duration BACKOFF = Duration.ofMinutes(5);
    private static final Duration LEASE = Duration.ofMinutes(10);
    private final GraphExtractionService graphs;
    private final ObjectProvider<GraphExtractionPort> port;
    private final RevisionClaims claims;
    private final ClusterPermits permits;
    private final ClusterSettings settings;

    GraphExtractionFlowImpl(GraphExtractionService graphs, ObjectProvider<GraphExtractionPort> port, ClusterMarks marks,
                            ClusterPermits permits, ClusterSettings settings) {
        this.graphs = graphs;
        this.port = port;
        this.claims = new RevisionClaims(marks, "graph", LEASE);
        this.permits = permits;
        this.settings = settings;
    }

    @Override
    public boolean runNext() {
        var next = claims.next(graphs::next, job -> job.revision());
        if (next.isEmpty()) return false;
        var job = next.get();
        // Extraction runs on the generation model, so it takes one of the generation slots counted across servers
        // (only with clustering on; one server leaves the count to the AI service). No free slot: try later.
        ClusterPermits.Permit permit;
        try {
            permit = settings.enabled() ? permits.acquire("generation", settings.generation()) : () -> { };
        } catch (ClusterBusyException busy) {
            claims.release(job.revision());
            return true;
        }
        try (permit) {
            var graph = extract(job);
            graphs.complete(job, graph);
            claims.done(job.revision());
            log.info("graph extracted revision={} entities={} relations={}", job.revision(),
                    graph.entities().size(), graph.relations().size());
        } catch (RuntimeException failure) {
            claims.failed(job.revision(), BACKOFF);
            log.warn("graph extraction failed revision={} reason={}", job.revision(), failure.getMessage());
        }
        return true;
    }

    @Override
    public ExtractedGraph extract(GraphExtractionJob job) {
        var extractor = port.getIfAvailable();
        if (extractor == null) throw new IllegalStateException("AI_UNAVAILABLE");
        if (job.text().isBlank()) return new ExtractedGraph("DUMMY", List.of(), List.of());
        return extractor.extract(job.text());
    }
}
