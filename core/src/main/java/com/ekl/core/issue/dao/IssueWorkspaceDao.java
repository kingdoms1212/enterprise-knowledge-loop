package com.ekl.core.issue.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueWorkspace;

public interface IssueWorkspaceDao {
    List<UUID> candidates(UUID organization, UUID after, int limit);

    Optional<IssueWorkspace.Row> findRow(ResourceReadScope scope);

    Optional<DetailRow> findDetail(ResourceReadScope scope);

    /** Active links of the issue in both directions, before the reader filter. */
    List<IssueWorkspace.Link> links(UUID organization, UUID issue);

    Optional<RawInput> rawInput(ResourceReadScope scope);

    /** Recent cleaned issues of the organization except this one, before the reader filter. */
    List<SimilarInput> similarPool(UUID organization, UUID issue, int limit);

    record SimilarInput(IssueWorkspace.Row row, String text) {
    }

    record DetailRow(IssueWorkspace.Row issue, String cleanText, String productCode, String urgencyHint,
                     long rowVersion, IssueWorkspace.Proposal proposal, UUID departmentId, String department,
                     String type, String urgency, String closeNote, IssueWorkspace.Decision decision,
                     IssueWorkspace.Outcome outcome, boolean pendingTasks, UUID handler, boolean knowledgeRequested) {
    }

    record RawInput(String title, String blob, byte[] checksum) {
    }
}
