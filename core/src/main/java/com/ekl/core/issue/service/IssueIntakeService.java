package com.ekl.core.issue.service;

import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.issue.IntakeChange;

public interface IssueIntakeService {
    CommandResult intake(RequestActor actor, String key, IntakeChange.Intake input);
    CommandResult intakeSynthetic(RequestActor actor, String key, IntakeChange.Intake input);

    IntakeChange.ImportResult importCsv(RequestActor actor, String key, UUID department, String csv);

    CommandResult triage(RequestActor actor, UUID id, String key, IntakeChange.Triage input);
}
