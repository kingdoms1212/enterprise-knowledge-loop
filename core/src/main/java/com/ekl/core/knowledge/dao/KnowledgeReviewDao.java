package com.ekl.core.knowledge.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.knowledge.KnowledgeReview.Pending;
import com.ekl.core.knowledge.KnowledgeReview.Version;

public interface KnowledgeReviewDao {
    Optional<Version> lockVersion(UUID organization, UUID knowledge, UUID version);
    Optional<Pending> step(UUID organization, UUID step);
    Optional<Pending> stepForVersion(UUID organization, UUID version, UUID assignment);
    boolean decidedByPerson(UUID line, UUID actor);
    byte[] caseSourceHash(UUID version);
    void agree(Pending step, UUID actor, String reason);
    boolean earlierStepsDone(UUID line);
    void verifyOutcome(UUID version, UUID actor);
    boolean samePerson(UUID first, UUID second);
    byte[] documentSourceHash(UUID version);
    UUID submit(UUID organization, Version version, UUID author, byte[] sources, byte[] targets,
                List<com.ekl.core.knowledge.KnowledgeReview.Adjustment> adds,
                List<com.ekl.core.knowledge.KnowledgeReview.Adjustment> excludes);

    /** Departments that would get an automatic agreement step (completed collaboration of the origin issue). */
    List<com.ekl.core.knowledge.KnowledgeReview.LineDepartment> automaticAgreements(UUID version);

    List<com.ekl.core.knowledge.KnowledgeReview.LineDepartment> activeDepartments(UUID organization);
    boolean matchesSubmission(Version version, byte[] sources, byte[] targets);
    void recordDecision(Version version, Pending step, UUID actor, String decision, String reason);

    /** A rejected issue draft turns the issue's knowledge setting off ("반려됨", design 6.3.3, review P3-4). */
    void rejectIssueKnowledge(UUID organization, UUID version, UUID actor);

    /** True when the version was drafted from an issue whose knowledge setting is off (rejected, not turned on again). */
    boolean issueKnowledgeOff(UUID version);
    List<UUID> agreementDepartments(UUID finalStep);

    boolean hasPlaceholder(UUID version, String marker);

    byte[] plannedTargetsHash(UUID version);

    java.util.Optional<UUID> openLine(UUID version);

    void withdraw(Version version, UUID line, UUID actor, String reason);

    List<SessionContext> approvers(UUID organization, UUID department, UUID drafter);
}
