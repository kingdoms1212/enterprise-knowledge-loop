package com.ekl.core.knowledge;

import com.fasterxml.jackson.annotation.JsonProperty;

public record IssueKnowledge(String title, String applicability,
                            @JsonProperty("expected_version") Long expectedVersion) {
    /** Marks a draft section the drafter must complete before submitting. */
    public static final String PLACEHOLDER = "[작성 필요]";
}
