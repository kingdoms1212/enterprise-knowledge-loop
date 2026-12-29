// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리): AI 제안과 사람 확정
package com.ekl.core.document;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Types of the document category: the AI suggestion of a version and the category a person confirmed. */
public final class DocumentCategory {
    private DocumentCategory() {}

    /** A parsed current version that has no suggestion yet, with the text sent to the model. */
    public record Job(UUID version, UUID document, String title, String text) {}

    /** The suggestion for the document's current version (null fields when there is none yet). */
    public record Suggestion(String category, String reason, List<String> flags, String mode,
                             OffsetDateTime createdAt) {}

    /**
     * What a reader of the document sees. decide: the viewer may confirm the category (the same people who may
     * publish the document).
     */
    public record View(String category, OffsetDateTime decidedAt, String overrideReason, Suggestion suggestion,
                       boolean decide) {}

    /** expected: the category the person saw (null when none was confirmed), so two people do not overwrite each other. */
    public record Decision(String category, String expected, String reason) {}
}
