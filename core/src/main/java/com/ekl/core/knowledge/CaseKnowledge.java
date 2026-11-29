package com.ekl.core.knowledge;

import com.fasterxml.jackson.annotation.JsonProperty;

public record CaseKnowledge(String title, String applicability,
                            @JsonProperty("expected_version") Long expectedVersion) {
}
