package com.ekl.common.acl;

import java.util.UUID;

/**
 * A request to create or recalculate a resource policy from its department template.
 *
 * <p>{@code receivedDepartmentId} and {@code primaryDepartmentId} resolve the template relation subjects
 * {@code RECEIVED_DEPARTMENT} and {@code PRIMARY_DEPARTMENT}. A relation without a value grants nothing.
 */
public record ResourcePolicyRegistration(UUID organizationId, UUID actorId, UUID resourceId, String resourceType,
                                         UUID departmentId, Integer classification, UUID parentId,
                                         UUID receivedDepartmentId, UUID primaryDepartmentId) {

    /** Registration with the default relations of the resource type. */
    public ResourcePolicyRegistration(UUID organizationId, UUID actorId, UUID resourceId, String resourceType,
                                      UUID departmentId, Integer classification, UUID parentId) {
        this(organizationId, actorId, resourceId, resourceType, departmentId, classification, parentId,
                "VOICE".equals(resourceType) ? departmentId : null,
                "CASE".equals(resourceType) ? departmentId : null);
    }
}
