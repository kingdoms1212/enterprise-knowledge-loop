// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.job.service;

import java.util.Optional;

import com.ekl.common.support.DocumentOutboxJob;

public interface DocumentIndexService {
    Optional<DocumentOutboxJob> claim(String eventType);
    Optional<DocumentOutboxJob> claimKnowledge(String eventType);
    void handleKnowledge(DocumentOutboxJob job, String eventType);
    void handle(DocumentOutboxJob job, String eventType);
    void retry(DocumentOutboxJob job);
}
