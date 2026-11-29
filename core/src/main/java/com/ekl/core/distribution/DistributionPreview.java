package com.ekl.core.distribution;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Design 3.8.2·3.8.4 and API POST /distributions/preview: counts only, never names. A target is a notification, not a
 * permission, so people outside the sharing scope or below the classification are shown as excluded, not granted.
 */
public final class DistributionPreview {
    private DistributionPreview() {
    }

    public record Request(@JsonProperty("version_id") UUID version,
                          @JsonProperty("department_ids") List<UUID> departments,
                          @JsonProperty("include_descendants") boolean includeDescendants,
                          @JsonProperty("excluded_department_ids") List<UUID> excluded) {
    }

    public record Department(UUID id, String name, boolean withinScope, int people, int readable, int outOfScope,
                             int clearanceShort) {
    }

    /** Totals count each person once even with concurrent assignments in several target departments. */
    public record Result(List<Department> departments, int people, int readable, int outOfScope, int clearanceShort) {
    }
}
