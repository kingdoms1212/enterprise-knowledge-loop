// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.job;

import com.ekl.core.job.service.DocumentIndexService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class DocumentIndexScheduler {
    private final DocumentIndexService jobs;

    DocumentIndexScheduler(DocumentIndexService jobs) {
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${ekl.ai.parse-poll-ms}")
    public void poll() {
        process("IndexRetire");
        process("IndexRequested");
        processKnowledge("IndexRetire");
        processKnowledge("KnowledgeIndexRequested");
        process("PipelineDocumentReindex");
        processKnowledge("PipelineKnowledgeReindex");
        process("CandidateDocumentIndex");
        processKnowledge("CandidateKnowledgeIndex");
    }

    private void processKnowledge(String eventType) {
        jobs.claimKnowledge(eventType).ifPresent(job -> {
            try {
                jobs.handleKnowledge(job, eventType);
            } catch (RuntimeException failure) {
                jobs.retry(job);
            }
        });
    }

    private void process(String eventType) {
        jobs.claim(eventType).ifPresent(job -> {
            try {
                jobs.handle(job, eventType);
            } catch (RuntimeException failure) {
                jobs.retry(job);
            }
        });
    }
}
