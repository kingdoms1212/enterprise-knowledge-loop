package com.ekl.core.retrieval.blo;

import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.retrieval.PipelineManagement;

public interface PipelineManagementBlo {
    PipelineManagement.Overview overview(RequestActor actor);
    CommandResult change(RequestActor actor, UUID version, String key, boolean rollback, PipelineManagement.Switch body);
}
