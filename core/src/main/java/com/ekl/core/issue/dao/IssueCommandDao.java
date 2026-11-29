package com.ekl.core.issue.dao;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;

public interface IssueCommandDao {
    boolean handlerInDepartment(UUID organization, UUID department, UUID handler);
    void confirmTriage(SessionContext session, TriagedIssue issue, String fromState);
    Optional<LinkTarget> linkTarget(UUID organization, UUID id);
    boolean activeLink(UUID from, UUID to, String type);
    UUID addLink(SessionContext session, UUID from, UUID to, String type, String note);
    Optional<UUID> removableLink(UUID organization, UUID issue, UUID link);
    void removeLink(UUID link, UUID actor, String reason);
    void closeDuplicate(UUID id, String state, long version, UUID actor, String note);
    void bumpVersion(UUID issueId);
    void setKnowledge(UUID issueId, long version, boolean enabled, UUID actor);
    Optional<SessionContext> handlerSession(UUID organization, UUID department, UUID handler);
    Optional<LockedIssue> lock(UUID organization, UUID id);
    Optional<HandlerContext> handlerContext(UUID organization, UUID issueId);
    List<IssueChange.HandlerOption> handlers(UUID organization, UUID department);
    void changeHandler(UUID issueId, UUID handler, UUID actor, String reason);
    boolean validAnalysis(UUID id, UUID analysis);
    boolean unfinishedTasks(UUID id);
    UUID addDecision(UUID id, UUID actor, UUID previous, UUID analysis, String decision, String reason);
    void recordDecision(UUID id, LockedIssue row, UUID decision, UUID actor);
    void addOutcome(UUID id, UUID decision, IssueChange.Outcome outcome);
    Optional<PublishedSource> publishedSource(UUID organization, IssueChange.Reference reference);
    Optional<PublishedSource> readablePublishedSource(UUID organization, IssueChange.Reference reference);
    void recordReference(UUID id, UUID actor, UUID decision, IssueChange.Reference reference, PublishedSource source);
    void close(UUID id, LockedIssue row, UUID actor, UUID decision, String type, String note, boolean knowledge);

    record LockedIssue(UUID department, String state, UUID decision, boolean knowledgeRequested, long version) {
    }

    record LinkTarget(UUID id, String state, String closedReason) {}
    record HandlerContext(UUID department, UUID handler, String state) {}

    record PublishedSource(UUID resource, String type, byte[] policyHash) {
    }
}
