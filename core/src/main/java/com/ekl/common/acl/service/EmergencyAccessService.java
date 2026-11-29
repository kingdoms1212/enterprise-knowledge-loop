package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.EmergencyAccess;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;

public interface EmergencyAccessService {
    CommandResult request(RequestActor actor, EmergencyAccess.Request input);
    List<EmergencyAccess.Item> list(RequestActor actor, String state);
    CommandResult decide(RequestActor actor, UUID id, EmergencyAccess.Decision input);
    CommandResult revoke(RequestActor actor, UUID id, EmergencyAccess.Close input);
    CommandResult cancel(RequestActor actor, UUID id, EmergencyAccess.Close input);
}
