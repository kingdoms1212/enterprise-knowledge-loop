// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
package com.ekl.core.knowledge.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.knowledge.KnowledgeWorkspace;

public interface KnowledgeWorkspaceDao {
    List<UUID> candidates(UUID organization, UUID account, UUID after, int limit);
    List<UUID> reviewCandidates(UUID organization, UUID assignment, UUID after, int limit);

    Optional<KnowledgeWorkspace.Row> row(ResourceReadScope scope);

    Optional<StoredDetail> detail(ResourceReadScope scope);
    /** [S073] The AI original (or failure) an issue draft began from; empty for a draft a person started. */
    Optional<KnowledgeWorkspace.AiDraft> aiDraft(UUID version);

    List<KnowledgeWorkspace.Source> liveSources(UUID version);

    int sourceCount(UUID version);

    record StoredDetail(KnowledgeWorkspace.Row version, String body, long rowVersion, UUID author, UUID department) {
    }
}
