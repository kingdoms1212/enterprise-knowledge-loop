// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
package com.ekl.core.job.service;

import java.util.Optional;

import com.ekl.common.document.port.DocumentParsingPort.ParsedDocument;
import com.ekl.common.support.DocumentOutboxJob;

public interface DocumentParseJobService {
    Optional<DocumentOutboxJob> claim();
    Optional<DocumentOutboxJob.Input> input(DocumentOutboxJob job);
    void succeed(DocumentOutboxJob job, ParsedDocument result);
    void fail(DocumentOutboxJob job, String code, boolean retryable);
}
