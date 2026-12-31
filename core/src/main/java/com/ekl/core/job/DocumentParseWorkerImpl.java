// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S060] 2026-12-09 BLO 패키지에서 작업자로 옮김: 단계별 Service 트랜잭션을 부르고 AI 호출은 트랜잭션 밖에서 함
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.job;

import java.io.IOException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.UUID;

import com.ekl.common.document.port.DocumentParsingPort;
import com.ekl.common.document.port.DocumentParsingPort.ParseRequest;
import com.ekl.common.document.port.DocumentParsingPort.ParsedDocument;
import com.ekl.common.support.DocumentOutboxJob;
import com.ekl.common.support.blob.BlobStore;
import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.job.service.DocumentParseJobService;
import com.ekl.framework.util.Hashes;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
/**
 * Parse worker: claims a job, reads the blob, calls the AI service outside any transaction and records the result. Each
 * database step is a short Service transaction.
 */
class DocumentParseWorkerImpl implements DocumentParseWorker {
    private final DocumentParseJobService jobs;
    private final DocumentParsingPort parser;
    private final BlobStore blobs;

    DocumentParseWorkerImpl(DocumentParseJobService jobs, DocumentParsingPort parser, BlobStore blobs) {
        this.jobs = jobs;
        this.parser = parser;
        this.blobs = blobs;
    }

    @Override
    public void processNext() {
        jobs.claim().ifPresent(this::process);
    }

    private void process(DocumentOutboxJob job) {
        var input = jobs.input(job);
        if (input.isEmpty()) {
            jobs.succeed(job, null);
            return;
        }
        if (job.exhausted()) {
            jobs.fail(job, "LEASE_EXHAUSTED", false);
            return;
        }
        var source = input.get();
        ParsedDocument result;
        try {
            var content = blobs.read(source.blob(), 10 * 1024 * 1024);
            if (!MessageDigest.isEqual(source.hash(), Hashes.sha256(content))) {
                jobs.fail(job, "BLOB_HASH_MISMATCH", false);
                return;
            }
            result = parser.parse(new ParseRequest(UUID.randomUUID(), "1", Instant.now().plusSeconds(20),
                    UUID.randomUUID(), job.id(), "document-parser-v1", job.version(), source.mime(), content));
        } catch (IOException failure) {
            jobs.fail(job, "BLOB_READ_FAILED", true);
            return;
        } catch (AiCallFailure failure) {
            jobs.fail(job, failure.getMessage(), failure.retryable());
            return;
        }
        jobs.succeed(job, result);
    }
}
