package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.NoReader;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;

public interface NoReaderService {
    List<UUID> organizations();
    int daily(UUID organization);
    List<NoReader.Item> list(RequestActor actor);
    CommandResult resolve(RequestActor actor, UUID id, NoReader.Resolve input);
}
