package com.ekl.core.voice.service;

import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.voice.VoiceChange;

public interface VoiceCommandService {
    CommandResult intake(RequestActor actor, String key, VoiceChange.Intake input);
    CommandResult intakeSynthetic(RequestActor actor, String key, VoiceChange.Intake input);

    VoiceChange.ImportResult importCsv(RequestActor actor, String key, UUID department, String csv);

    CommandResult triage(RequestActor actor, UUID id, String key, VoiceChange.Triage input);
}
