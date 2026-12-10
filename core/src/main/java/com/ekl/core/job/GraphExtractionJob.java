// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S061] 2026-12-10 GraphRAG: 검증된 지식·문서에서 엔티티와 관계 추출
package com.ekl.core.job;

import java.util.UUID;

/** An index revision of a published document or knowledge version that has no graph yet. */
public record GraphExtractionJob(UUID revision, UUID organization, UUID resource, String type, String text) {
}
