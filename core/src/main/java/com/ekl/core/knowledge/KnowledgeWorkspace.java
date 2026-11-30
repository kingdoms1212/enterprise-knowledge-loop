package com.ekl.core.knowledge;

import java.util.List;
import java.util.UUID;

public final class KnowledgeWorkspace {
    private KnowledgeWorkspace() {
    }

    public record Row(UUID id, UUID knowledgeId, String title, int versionNumber, String kind, String state) {
    }

    /**
     * A source of a knowledge version. {@code current} is false when a document source has since been withdrawn or
     * replaced by a newer published version: the knowledge stays readable under its own policy and dependencies,
     * but it needs review and cannot be submitted or approved on the old evidence.
     */
    public record Source(UUID documentId, UUID issueId, String title, Integer versionNumber, String locator,
                         boolean current, UUID id, String role) {
    }

    public record Detail(Row version, String body, long rowVersion, boolean canEdit, boolean canSubmit,
                         KnowledgeReview.Step approval, List<Source> sources, boolean canWithdraw,
                         boolean canDistribute) {
    }
}
