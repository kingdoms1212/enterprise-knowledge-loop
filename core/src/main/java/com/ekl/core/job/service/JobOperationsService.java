package com.ekl.core.job.service;

import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.job.JobOperations;

public interface JobOperationsService {
    boolean available(RequestActor actor);
    JobOperations.Dashboard dashboard(RequestActor actor);
    JobOperations.Job find(RequestActor actor, UUID id);
    CommandResult retry(RequestActor actor, UUID id, String key, JobOperations.Retry request);
}
