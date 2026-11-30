// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;

public interface KnowledgeRevisionDao {
    /** The active published version of the knowledge, locked, with its policy department and classification. */
    Optional<Published> lockActivePublished(UUID organization, UUID knowledge, UUID version);

    /** The open (DRAFT or REVIEW) version of the knowledge, if one exists. */
    Optional<UUID> openVersion(UUID knowledge);

    /** Inserts version max+1 copying kind, body and sources of the published version. */
    void insertRevision(UUID knowledge, UUID published, UUID revision, UUID actor);

    void audit(UUID organization, UUID actor, UUID published, UUID revision);

    record Published(UUID id, UUID knowledgeId, UUID department, int classification) {
    }
}
