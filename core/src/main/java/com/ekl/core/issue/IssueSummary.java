package com.ekl.core.issue;

import java.util.UUID;

public record IssueSummary(UUID id, String title, String state, String closeType) {
}
