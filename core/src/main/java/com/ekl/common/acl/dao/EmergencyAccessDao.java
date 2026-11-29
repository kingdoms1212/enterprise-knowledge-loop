package com.ekl.common.acl.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmergencyAccessDao {
    Optional<Integer> assignmentClearance(UUID assignment);

    Optional<Integer> accountClearance(UUID organization, UUID account);

    /** Locks the resource policy row; the caller already holds the organization gate. */
    Optional<Target> lockTarget(UUID organization, UUID resource);

    UUID create(UUID organization, UUID resource, UUID requester, String reason, int minutes);

    Optional<Grant> lock(UUID organization, UUID id);

    List<Grant> list(UUID organization, UUID requester, String state);

    void approve(Grant grant, UUID actor, String reason, OffsetDateTime from, OffsetDateTime until);

    void reject(Grant grant, UUID actor, String reason);

    void revoke(Grant grant, UUID actor, String reason);

    void cancel(Grant grant);

    UUID userPrincipal(UUID organization, UUID account);

    /** All rows of the ACL, emergency rows included. */
    List<Entry> entries(UUID acl);

    UUID writeEmergencyAcl(UUID organization, UUID actor, List<Entry> entries);

    Optional<UUID> policyAcl(UUID organization, UUID resource);

    void audit(UUID organization, UUID actor, UUID resource, String type, String action, UUID grant, UUID ownerDepartment);

    record Target(UUID id, String type, UUID ownerDepartment, Integer classification, boolean blocked) {
    }

    record Grant(UUID id, UUID resource, String resourceType, String ownerDepartment, UUID ownerDepartmentId,
                 Integer classification, UUID requester, String requesterName, String reason, int minutes, String state,
                 OffsetDateTime createdAt, OffsetDateTime expiresAt, String decisionReason, String revokeReason,
                 long rowVersion) {
    }

    record Entry(UUID principalId, String action, String effect, OffsetDateTime validFrom, OffsetDateTime expiresAt,
                 UUID grant) {
    }
}
