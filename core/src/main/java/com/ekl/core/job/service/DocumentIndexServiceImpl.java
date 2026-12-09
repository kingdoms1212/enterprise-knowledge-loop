// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
package com.ekl.core.job.service;

import java.util.Optional;

import com.ekl.common.support.service.CommandService;
import com.ekl.core.job.DocumentOutboxJob;
import com.ekl.core.job.blo.DocumentIndexBlo;
import com.ekl.core.job.dao.DocumentIndexDao;
import com.ekl.core.job.dao.DocumentOutboxDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DocumentIndexServiceImpl implements DocumentIndexService {
    private final DocumentOutboxDao jobs;
    private final DocumentIndexDao dao;
    private final DocumentIndexBlo index;
    private final CommandService commands;

    DocumentIndexServiceImpl(DocumentOutboxDao jobs, DocumentIndexDao dao, DocumentIndexBlo index,
                             CommandService commands) {
        this.jobs = jobs;
        this.dao = dao;
        this.index = index;
        this.commands = commands;
    }

    @Override
    @Transactional
    public Optional<DocumentOutboxJob> claim(String eventType) {
        return jobs.claim(eventType);
    }

    @Override
    @Transactional
    public Optional<DocumentOutboxJob> claimKnowledge(String eventType) {
        return jobs.claimKnowledge(eventType);
    }

    @Override
    @Transactional
    public void handle(DocumentOutboxJob job, String eventType) {
        handle(job, eventType, false);
    }

    @Override
    @Transactional
    public void handleKnowledge(DocumentOutboxJob job, String eventType) {
        handle(job, eventType, true);
    }

    private void handle(DocumentOutboxJob job, String eventType, boolean knowledge) {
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
            if (knowledge) dao.retireKnowledge(job.document());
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
    @Transactional
    public void retry(DocumentOutboxJob job) {
        if (jobs.lockLease(job)) {
            retry(job, "INDEX_WRITE_FAILED");
        }
    }

    private void retry(DocumentOutboxJob job, String code) {
        jobs.finish(job, job.attempts() < job.maxAttempts() ? "RETRY_WAIT" : "FAILED", code);
    }
}
