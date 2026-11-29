package com.ekl.core.issue.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.issue.IntakeChange;

public interface IssueIntakeDao {
    Optional<UUID> primaryDepartment(SessionContext session);
    boolean validCustomer(UUID organization, UUID customer);
    Optional<UUID> duplicate(UUID organization, byte[] hash, String channel, String externalId);
    void create(SessionContext session, UUID id, UUID department, String channel, boolean synthetic, String externalId,
                byte[] hash, IntakeChange.Intake input, String blob, byte[] blobHash, int size);
    Optional<LockedVoice> lock(UUID organization, UUID id);

    record LockedVoice(String title, String product, String status, long version, int classification, UUID received,
                       String proposedType, String proposedUrgency, String proposedDepartment) {
    }
}
