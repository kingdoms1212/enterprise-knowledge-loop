// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S060] 2026-12-09 서비스의 DAO 직접 호출을 BLO로 옮김 (계층 규칙: Service → BLO → DAO)
package com.ekl.core.job.blo;

import java.util.Optional;

import com.ekl.common.support.DocumentOutboxJob;

/** Outbox steps of an index job: claim, index or retire under the organization lock, retry. */
public interface DocumentIndexJobBlo {
    Optional<DocumentOutboxJob> claim(String eventType, boolean knowledge);

    void handle(DocumentOutboxJob job, String eventType, boolean knowledge);

    void retry(DocumentOutboxJob job);
}
