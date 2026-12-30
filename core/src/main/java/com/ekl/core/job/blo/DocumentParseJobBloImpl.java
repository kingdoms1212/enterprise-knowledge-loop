// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S060] 2026-12-09 서비스의 DAO 직접 호출을 BLO로 옮김 (계층 규칙: Service → BLO → DAO)
package com.ekl.core.job.blo;

import java.util.Optional;

import com.ekl.common.document.port.DocumentParsingPort.ParsedDocument;
import com.ekl.common.document.dao.DocumentDao;
import com.ekl.common.support.DocumentOutboxJob;
import com.ekl.common.support.dao.OutboxDao;
import com.ekl.core.job.dao.DocumentParseJobDao;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class DocumentParseJobBloImpl implements DocumentParseJobBlo {
    private final OutboxDao jobs;
    private final DocumentParseJobDao dao;
    private final DocumentDao documents;
    private final JsonMapper json;

    DocumentParseJobBloImpl(OutboxDao jobs, DocumentParseJobDao dao, DocumentDao documents, JsonMapper json) {
        this.jobs = jobs;
        this.dao = dao;
        this.documents = documents;
        this.json = json;
    }

    @Override
    public Optional<DocumentOutboxJob> claim() {
        return jobs.claim("ParseRequested");
    }

    @Override
    public Optional<DocumentOutboxJob.Input> input(DocumentOutboxJob job) {
        return dao.input(job);
    }

    @Override
    public void succeed(DocumentOutboxJob job, ParsedDocument result) {
        if (!jobs.lockLease(job)) {
            return;
        }
        if (result != null) {
            documents.recordParse(job.document(), job.version(), result.status().name(), result.segments().isEmpty()
                    ? null : json.writeValueAsString(result.segments()));
        }
        jobs.finish(job, "SUCCEEDED", null);
    }

    @Override
    public void fail(DocumentOutboxJob job, String code, boolean retryable) {
        if (!jobs.lockLease(job)) {
            return;
        }
        boolean retry = retryable && job.attempts() < job.maxAttempts();
        if (!retry) {
            documents.recordParse(job.document(), job.version(), "FAILED", null);
        }
        jobs.finish(job, retry ? "RETRY_WAIT" : "FAILED", code);
    }
}
