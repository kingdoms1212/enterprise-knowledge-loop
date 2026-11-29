package com.ekl.core.issue.blo;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.common.support.CursorPage;
import com.ekl.core.issue.IssueWorkspace;

public interface IssueWorkspaceBlo {
    CursorPage<IssueWorkspace.Row> list(SessionContext session, String cursor, int limit);

    Optional<IssueWorkspace.Detail> find(SessionContext session, UUID id);

    Optional<IssueWorkspace.Raw> raw(SessionContext session, UUID id);

    IssueWorkspace.Capabilities capabilities(SessionContext session);
}
