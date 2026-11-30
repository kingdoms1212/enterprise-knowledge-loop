// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.job.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.Chunk;
import com.ekl.core.job.DocumentIndexJob.Source;
import com.ekl.core.job.DocumentOutboxJob;

public interface DocumentIndexDao {
    Optional<UUID> organization(UUID document);
    Optional<UUID> knowledgeOrganization(UUID version);
    Optional<Source> publishedKnowledgeSource(DocumentOutboxJob job);
    Optional<Source> publishedSource(DocumentOutboxJob job);
    UUID createRevision(UUID document, Source source, boolean knowledge);
    void writeKeywordIndex(DocumentOutboxJob job, Source source, UUID revision, List<Chunk> chunks, boolean knowledge);
    void retireKnowledge(UUID version);
    void supersedeInactive(UUID document);
}
