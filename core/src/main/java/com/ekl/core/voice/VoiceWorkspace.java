package com.ekl.core.voice;

import java.time.OffsetDateTime;
import java.util.UUID;

public final class VoiceWorkspace {
    private VoiceWorkspace() {
    }

    public record Row(UUID id, String title, String channel, String piiStatus, String triageStatus,
                      OffsetDateTime receivedAt, boolean synthetic) {
    }

    public record Detail(Row voice, String cleanText, String productCode, String urgencyHint,
                         long rowVersion, boolean canTriage, boolean canReadRaw, Proposal proposal) {
    }

    public record Raw(String title, String body) {}

    public record Proposal(String type, String urgency, String department, String mode) {
    }

    public record Capabilities(boolean intake, boolean csvImport) {
    }
}
