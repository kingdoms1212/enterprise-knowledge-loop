// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.core.document.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.document.DocumentLibrary;

public interface DocumentLibraryDao {
    Optional<UUID> department(SessionContext session);
    boolean ownsDocument(SessionContext session, UUID document);

    java.util.Optional<java.time.OffsetDateTime> emergencyUntil(SessionContext session, UUID document);

    List<Candidate> documentCandidates(SessionContext session, UUID department, DocumentLibrary.View view,
                                       UUID folder, Candidate after, int limit);

    List<FolderCandidate> folderCandidates(UUID organization, UUID department, UUID parent, UUID after, int limit);

    record Candidate(UUID id, OffsetDateTime orderTime, OffsetDateTime updatedAt) {
    }

    record FolderCandidate(UUID id, long rowVersion) {
    }
}
