package com.ekl.common.organization.service;

import java.util.List;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.common.organization.DepartmentSuccession;

public interface DepartmentSuccessionService {
    DepartmentSuccession.Dashboard list(RequestActor actor);
    CommandResult create(RequestActor actor, String key, DepartmentSuccession.Create input);
    DepartmentSuccession.Event preview(RequestActor actor, UUID id, DepartmentSuccession.Change input);
    DepartmentSuccession.Event approve(RequestActor actor, UUID id, DepartmentSuccession.Approval input);
    DepartmentSuccession.Event apply(RequestActor actor, UUID id, DepartmentSuccession.Change input);
    DepartmentSuccession.Event cancel(RequestActor actor, UUID id, DepartmentSuccession.Change input);
    List<DepartmentSuccession.Item> items(RequestActor actor, UUID id);
}
