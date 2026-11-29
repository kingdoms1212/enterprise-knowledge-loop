package com.ekl.core.issue.service;

import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.blo.IssueIntakeBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueIntakeServiceImpl implements IssueIntakeService {
    private final IssueIntakeBlo blo;

    IssueIntakeServiceImpl(IssueIntakeBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional
    public CommandResult intake(RequestActor actor, String key, IntakeChange.Intake input) {
        return blo.intake(actor, key, input);
    }

    @Override
    @Transactional
    public CommandResult intakeSynthetic(RequestActor actor, String key, IntakeChange.Intake input) {
        return blo.intakeSynthetic(actor, key, input);
    }

    @Override
    @Transactional
    public IntakeChange.ImportResult importCsv(RequestActor actor, String key, UUID department, String csv) {
        return blo.importCsv(actor, key, department, csv);
    }

    @Override
    @Transactional
    public CommandResult triage(RequestActor actor, UUID id, String key, IntakeChange.Triage input) {
        return blo.triage(actor, id, key, input);
    }
}
