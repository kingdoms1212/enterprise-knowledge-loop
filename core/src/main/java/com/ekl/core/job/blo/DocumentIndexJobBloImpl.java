// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S060] 2026-12-09 서비스의 DAO 직접 호출을 BLO로 옮김 (계층 규칙: Service → BLO → DAO)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.job.blo;

import java.util.Optional;

import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.support.DocumentOutboxJob;
import com.ekl.core.job.dao.DocumentIndexDao;
import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.common.support.dao.OutboxDao;
import org.springframework.stereotype.Component;

@Component
class DocumentIndexJobBloImpl implements DocumentIndexJobBlo {
    private final OutboxDao jobs;
    private final DocumentIndexDao dao;
    private final KnowledgeDao knowledgeRecords;
    private final DocumentIndexBlo index;
    private final CommandBlo commands;

    DocumentIndexJobBloImpl(OutboxDao jobs, DocumentIndexDao dao, DocumentIndexBlo index,
                            CommandBlo commands, KnowledgeDao knowledgeRecords) {
        this.knowledgeRecords = knowledgeRecords;
        this.jobs = jobs;
        this.dao = dao;
        this.index = index;
        this.commands = commands;
    }

    @Override
    public Optional<DocumentOutboxJob> claim(String eventType, boolean knowledge) {
        return knowledge ? jobs.claimKnowledge(eventType) : jobs.claim(eventType);
    }

    @Override
    public void handle(DocumentOutboxJob job, String eventType, boolean knowledge) {
        var organization = knowledge ? dao.knowledgeOrganization(job.document()) : dao.organization(job.document());
        organization.ifPresent(commands::lockOrganization);
        if (!jobs.lockLease(job)) return;
        if (job.exhausted()) {
            jobs.finish(job, "FAILED", "LEASE_EXHAUSTED");
            return;
        }
        if (organization.isEmpty()) {
            jobs.finish(job, "SUCCEEDED", null);
            return;
        }
        if ("IndexRetire".equals(eventType)) {
            if (knowledge) {
                knowledgeRecords.deactivateIndex(job.document());
                dao.retireKnowledge(job.document());
            }
            else dao.supersedeInactive(job.document());
            jobs.finish(job, "SUCCEEDED", null);
            return;
        }
        var source = (knowledge ? dao.publishedKnowledgeSource(job) : dao.publishedSource(job)).orElse(null);
        if (source == null) {
            jobs.finish(job, "SUCCEEDED", null);
        } else if (source.parsedSegments() == null) {
            jobs.finish(job, "FAILED", "PARSE_RESULT_MISSING");
        } else if (job.pipeline() != null) {
            // Candidate index: built with the candidate pipeline next to the active index and never published. Once
            // the candidate is active there is nothing left to prepare.
            if (!job.pipeline().equals(source.pipeline())) index.write(job, source.withPipeline(job.pipeline()), knowledge, false);
            jobs.finish(job, "SUCCEEDED", null);
        } else if (source.pipeline() == null) {
            retry(job, "PIPELINE_NOT_CONFIGURED");
        } else {
            index.write(job, source, knowledge, true);
            jobs.finish(job, "SUCCEEDED", null);
        }
    }

    @Override
    public void retry(DocumentOutboxJob job) {
        if (jobs.lockLease(job)) {
            retry(job, "INDEX_WRITE_FAILED");
        }
    }

    private void retry(DocumentOutboxJob job, String code) {
        jobs.finish(job, job.attempts() < job.maxAttempts() ? "RETRY_WAIT" : "FAILED", code);
    }
}
