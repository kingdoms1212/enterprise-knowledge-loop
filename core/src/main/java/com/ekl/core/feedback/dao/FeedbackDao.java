package com.ekl.core.feedback.dao;

import java.util.Optional;
import java.util.UUID;

public interface FeedbackDao {
    /** True when the query was asked by this person in this organization. */
    boolean ownRequest(UUID organization, UUID request, UUID actor);

    /** Locks the author's feedback rows for the target and returns an existing one. */
    Optional<UUID> existing(UUID author, Row row);

    UUID insert(UUID author, Row row);

    /** targetKind is null for NEEDS_IMPROVEMENT on published knowledge (V17 comment). */
    record Row(String targetKind, UUID ragRequestId, UUID issueId, UUID knowledgeVersionId, String rating,
               String reasonCode, String reason) {
    }
}
