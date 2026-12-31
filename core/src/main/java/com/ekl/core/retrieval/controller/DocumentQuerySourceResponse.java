// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.retrieval.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;

/** DocumentQuery.Source의 응답 JSON 모양(칸·이름 같음). */
record DocumentQuerySourceResponse(@JsonProperty("citation_key") String citationKey,
                                   @JsonProperty("document_id") UUID documentId,
                                   @JsonProperty("document_version_id") UUID versionId,
                                   @JsonProperty("version_number") int versionNumber,
                                   String title,
                                   Integer page,
                                   Integer paragraph,
                                   @JsonProperty("knowledge_version_id") UUID knowledgeVersionId,
                                   @JsonProperty("evidence_path") DocumentQueryEvidencePathResponse evidencePath) {
}
