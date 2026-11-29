package com.ekl.core.issue.blo;

import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.issue.IntakeChange;

public interface IssueIntakeBlo {
    CommandResult intake(RequestActor actor, String key, IntakeChange.Intake input);

    /** Internal test intake into the SYNTHETIC demo dataset (design 1.10.3). */
    CommandResult intakeSynthetic(RequestActor actor, String key, IntakeChange.Intake input);

    IntakeChange.ImportResult importCsv(RequestActor actor, String key, UUID department, String csv);

    CommandResult triage(RequestActor actor, UUID id, String key, IntakeChange.Triage input);
}
