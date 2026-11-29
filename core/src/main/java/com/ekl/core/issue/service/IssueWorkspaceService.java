package com.ekl.core.issue.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CursorPage;
import com.ekl.core.issue.IssueWorkspace;

public interface IssueWorkspaceService {
    CursorPage<IssueWorkspace.Row> list(RequestActor actor, String cursor, int limit);

    Optional<IssueWorkspace.Detail> find(RequestActor actor, UUID id);

    Optional<IssueWorkspace.Raw> raw(RequestActor actor, UUID id);

    IssueWorkspace.Capabilities capabilities(RequestActor actor);

    Optional<List<IssueWorkspace.Similar>> similar(RequestActor actor, UUID id);
}
