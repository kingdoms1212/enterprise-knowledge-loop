package com.ekl.core.voice.dao;

import java.util.Optional;
import java.util.UUID;

public interface VoiceIntakeJobDao {
    record Event(UUID id, UUID voice) {}
    record Input(String title, String blob, byte[] hash, UUID department, String urgency) {}

    Optional<Event> lockNext();
    Optional<Input> lockInput(Event event);
    void cleaned(Event event, String title, String text, String type, String urgency, UUID department);
    void quarantine(Event event, String piiStatus);
    void finish(Event event, String status, String error);
}
