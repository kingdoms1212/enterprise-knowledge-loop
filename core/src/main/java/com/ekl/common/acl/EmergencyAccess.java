package com.ekl.common.acl;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Design 3.15.3 and 6.3.9: a short, audited READ-only grant that skips the business-scope condition only. */
public final class EmergencyAccess {
    private EmergencyAccess() {
    }

    public record Request(@JsonProperty("resource_id") UUID resourceId, String reason, Integer minutes) {
    }

    public record Decision(String decision, String reason, @JsonProperty("expected_version") Long expectedVersion) {
    }

    public record Close(String reason, @JsonProperty("expected_version") Long expectedVersion) {
    }

    /** Management information only: no title or body of the resource (3.15.1). */
    public record Item(UUID id, UUID resourceId, String resourceType, String ownerDepartment, Integer classification,
                       String requester, String reason, int minutes, String state, boolean expired,
                       OffsetDateTime createdAt, OffsetDateTime expiresAt, String decisionReason, String revokeReason,
                       long rowVersion, boolean canDecide, boolean canRevoke, boolean canCancel) {
    }
}
