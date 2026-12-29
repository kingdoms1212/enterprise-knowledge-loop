// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S082] 2026-12-30 문서 성격(AI 제안과 사람 확정)
package com.ekl.core.document;

import java.time.OffsetDateTime;
import java.util.List;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;

/**
 * emergencyUntil is set only while the caller reads through an approved emergency grant (3.15.3). category: the
 * confirmed category and the AI suggestion of the current version (S082).
 */
public record DocumentDetail(DocumentSummary document, List<DocumentVersionSummary> versions, PolicySummary policy,
                             Actions actions, OffsetDateTime emergencyUntil, DocumentCategory.View category) {
    public DocumentDetail {
        versions = List.copyOf(versions);
    }

    public record PolicySummary(String origin, int classificationLevel) {
    }

    public record Actions(boolean uploadVersion, boolean publish, boolean retire) {
    }
}
