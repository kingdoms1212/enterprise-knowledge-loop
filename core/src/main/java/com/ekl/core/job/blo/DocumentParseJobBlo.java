// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S060] 2026-12-09 서비스의 DAO 직접 호출을 BLO로 옮김 (계층 규칙: Service → BLO → DAO)
package com.ekl.core.job.blo;

import java.util.Optional;

import com.ekl.common.document.port.DocumentParsingPort.ParsedDocument;
import com.ekl.common.support.DocumentOutboxJob;

/** Outbox steps of a parse job: claim, read the input, record success or failure under the job's lease. */
public interface DocumentParseJobBlo {
    Optional<DocumentOutboxJob> claim();

    Optional<DocumentOutboxJob.Input> input(DocumentOutboxJob job);

    void succeed(DocumentOutboxJob job, ParsedDocument result);

    void fail(DocumentOutboxJob job, String code, boolean retryable);
}
