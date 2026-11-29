package com.ekl.core.document;

import java.time.OffsetDateTime;
import java.util.List;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;

/** emergencyUntil is set only while the caller reads through an approved emergency grant (3.15.3). */
public record DocumentDetail(DocumentSummary document, List<DocumentVersionSummary> versions, PolicySummary policy,
                             Actions actions, OffsetDateTime emergencyUntil) {
    public DocumentDetail {
        versions = List.copyOf(versions);
    }

    public record PolicySummary(String origin, int classificationLevel) {
    }

    public record Actions(boolean uploadVersion, boolean publish, boolean retire) {
    }
}
