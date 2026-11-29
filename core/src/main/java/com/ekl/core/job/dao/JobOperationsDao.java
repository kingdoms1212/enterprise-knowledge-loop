package com.ekl.core.job.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.job.JobOperations;

public interface JobOperationsDao {
    List<JobOperations.Job> recent(UUID organization);
    Optional<JobOperations.Job> find(UUID organization, UUID id, boolean lock);
    List<JobOperations.Distribution> distributions(UUID organization);
    boolean resetSource(JobOperations.Job job);
    void requeue(SessionContext session, UUID id, String reason);
}
