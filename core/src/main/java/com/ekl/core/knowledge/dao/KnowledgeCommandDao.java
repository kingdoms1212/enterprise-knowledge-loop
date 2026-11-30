// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;

public interface KnowledgeCommandDao {
    Optional<LockedVersion> lock(UUID organization, UUID id, UUID version);
    void retire(UUID id, UUID version, long revision, String reason);
    void editDraft(UUID version, long revision, UUID actor, String body, byte[] hash);

    /** Policy classification of the version (a source above it would leak through the knowledge). */
    int classification(UUID version);

    boolean hasDocumentSource(UUID version, UUID documentVersion);

    void addRelatedSource(UUID version, UUID documentVersion, UUID document, String locator);

    /** Removes a RELATED document source; false when it is not one. Keeps the dependency if another source still needs it. */
    boolean removeRelatedSource(UUID version, UUID source);

    void touch(UUID version, long revision);

    record LockedVersion(String state, long revision, UUID acl) {
    }
}
