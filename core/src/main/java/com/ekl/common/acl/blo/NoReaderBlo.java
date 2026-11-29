package com.ekl.common.acl.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.NoReader;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;

public interface NoReaderBlo {
    /** Runs inside the caller's transaction after an ACL replacement or organization change. */
    int check(UUID organization, List<UUID> resources, String detectedBy, UUID sourceEvent);
    List<UUID> organizations();
    int daily(UUID organization);
    List<NoReader.Item> list(RequestActor actor);
    CommandResult resolve(RequestActor actor, UUID id, NoReader.Resolve input);
}
