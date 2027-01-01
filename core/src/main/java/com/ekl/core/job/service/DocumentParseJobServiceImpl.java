// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S060] 2026-12-09 서비스의 DAO 직접 호출을 BLO로 옮김 (계층 규칙: Service → BLO → DAO)
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.core.job.service;

import java.util.Optional;

import com.ekl.common.document.port.DocumentParsingPort.ParsedDocument;
import com.ekl.common.support.DocumentOutboxJob;
import com.ekl.core.job.blo.DocumentParseJobBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Each step is its own short transaction, so no lock or connection is held while the AI service parses. */
@Service
class DocumentParseJobServiceImpl implements DocumentParseJobService {
    private final DocumentParseJobBlo jobs;

    DocumentParseJobServiceImpl(DocumentParseJobBlo jobs) {
        this.jobs = jobs;
    }

    @Override
    public Optional<DocumentOutboxJob> claim() {
        return jobs.claim();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DocumentOutboxJob.Input> input(DocumentOutboxJob job) {
        return jobs.input(job);
    }

    @Override
    public void succeed(DocumentOutboxJob job, ParsedDocument result) {
        jobs.succeed(job, result);
    }

    @Override
    public void fail(DocumentOutboxJob job, String code, boolean retryable) {
        jobs.fail(job, code, retryable);
    }
}
