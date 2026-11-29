package com.ekl.core.issue;

import java.util.UUID;

/** Values a triage officer confirmed on an issue (ADR18: triage changes the issue's state, it creates nothing). */
public record TriagedIssue(UUID id, UUID department, UUID handler, UUID receivedDepartment, int classification,
                           String type, String urgency, String overrideReason, long version) {
}
