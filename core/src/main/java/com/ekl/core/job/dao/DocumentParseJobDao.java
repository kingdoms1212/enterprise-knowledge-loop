// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
package com.ekl.core.job.dao;

import java.util.Optional;

import com.ekl.core.job.DocumentOutboxJob;

public interface DocumentParseJobDao extends DocumentOutboxDao {
    Optional<DocumentOutboxJob.Input> input(DocumentOutboxJob job);
    void updateDocument(DocumentOutboxJob job, String status, String result);
}
