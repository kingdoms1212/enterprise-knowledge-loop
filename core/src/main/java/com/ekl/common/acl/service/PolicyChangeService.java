package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.acl.PolicyChange;

public interface PolicyChangeService {
    PolicyChange.View view(RequestActor actor, String kind, UUID id);
    PolicyChange.Preview preview(RequestActor actor, String kind, UUID id, PolicyChange.Edit edit);
    PolicyChange.Result apply(RequestActor actor, String kind, UUID id, PolicyChange.Apply request);
    PolicyChange.Result move(RequestActor actor, String kind, UUID id, PolicyChange.Move request);
    List<PolicyChange.Pending> pending(RequestActor actor);
    PolicyChange.Pending decide(RequestActor actor, UUID id, PolicyChange.Decision input);
}
