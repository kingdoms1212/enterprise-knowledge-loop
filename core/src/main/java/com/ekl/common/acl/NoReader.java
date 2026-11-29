package com.ekl.common.acl;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Design 3.15.2: resources nobody can read, shown as management information only. */
public final class NoReader {
    private NoReader() {
    }

    public record Resolve(String resolution, String note) {
    }

    /** title is filled only when the caller can READ the resource itself. */
    public record Item(UUID id, UUID resourceId, String resourceType, String ownerDepartment, Integer classification,
                       String detectedBy, OffsetDateTime detectedAt, String title, boolean canRequestEmergency) {
    }
}
