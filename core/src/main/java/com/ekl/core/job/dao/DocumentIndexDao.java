// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.job.dao;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.Chunk;
import com.ekl.core.job.DocumentIndexJob.PendingTokens;
import com.ekl.core.job.DocumentIndexJob.PendingVectors;
import com.ekl.core.job.DocumentIndexJob.Source;
import com.ekl.common.support.DocumentOutboxJob;

public interface DocumentIndexDao {
    Optional<UUID> organization(UUID document);
    Optional<UUID> knowledgeOrganization(UUID version);
    Optional<Source> publishedKnowledgeSource(DocumentOutboxJob job);
    Optional<Source> publishedSource(DocumentOutboxJob job);
    UUID createRevision(UUID document, Source source, boolean knowledge);
    /** Writes chunks of a revision. A candidate revision ({@code publish} false) is never made active. */
    void writeKeywordIndex(DocumentOutboxJob job, Source source, UUID revision, List<Chunk> chunks, boolean knowledge,
                           boolean publish);
    /** The organization's active pipeline version, if any. */
    Optional<UUID> activePipeline(UUID organization);

    /** [S063] The oldest revision of a Kiwi pipeline whose chunks still need keyword tokens. */
    Optional<PendingTokens> nextPendingTokens(List<UUID> skipped);

    boolean completeTokens(PendingTokens pending, Map<UUID, String> tokens);
    void retireKnowledge(UUID version);
    Optional<PendingVectors> nextPendingVectors(List<UUID> skipped);
    boolean completeVectors(PendingVectors pending, Map<UUID, String> vectors);
    void supersedeInactive(UUID document);

    /** Other revisions of this knowledge version on the active pipeline are no longer searched. */
    void supersedeOtherKnowledgeRevisions(UUID version);
}
