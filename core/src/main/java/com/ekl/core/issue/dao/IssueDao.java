// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: IssueCommandDao를 합쳐 이슈 표의 유일한 쓰기 DAO로
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
// [S103] 2027-01-01 운영 코드에서 부르는 곳이 없는 메서드 지움
package com.ekl.core.issue.dao;

import com.ekl.core.issue.LockedVoice;
import com.ekl.core.issue.PublishedSource;
import com.ekl.core.issue.ClosedCase;
import com.ekl.core.issue.LockedIssue;
import com.ekl.core.issue.LinkTarget;
import com.ekl.core.issue.HandlerContext;
import com.ekl.core.issue.IssueIntakeJobInput;
import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.IssueSummary;
import com.ekl.framework.dao.TableDao;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.TriagedIssue;

/**
 * The owner of issues and their child tables (assignments, state transitions, links, decisions, outcomes and
 * references). Every write to those tables is here; other DAOs only read them.
 */
public interface IssueDao extends TableDao<IssueSummary> {

    boolean handlerInDepartment(UUID organization, UUID department, UUID handler);

    void confirmTriage(SessionContext session, TriagedIssue issue, String fromState);

    Optional<LinkTarget> linkTarget(UUID organization, UUID id);

    boolean activeLink(UUID from, UUID to, String type);

    UUID addLink(SessionContext session, UUID from, UUID to, String type, String note);

    Optional<UUID> removableLink(UUID organization, UUID issue, UUID link);

    void removeLink(UUID link, UUID actor, String reason);

    void closeDuplicate(UUID id, String state, long version, UUID actor, String note);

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

    boolean resetFailedVoiceIntake(UUID issue);

    Optional<IssueIntakeJobInput> lockVoiceInput(UUID issue);

    /** Locks the issue while its suggestion is written; empty when it left the intake states meanwhile. */
    boolean lockVoiceForSuggestion(UUID issue);

    void voiceCleaned(UUID issue, String title, String text);

    void voiceAnalyzed(UUID issue, String state);

    void quarantineVoice(UUID issue, String piiStatus);

    Optional<ClosedCase> lockClosedCase(UUID organization, UUID id);

    void knowledgeRequested(UUID id, UUID actor);

    void requireApplicability(UUID outcome, String applicability);

    UUID addNoActionOutcome(ClosedCase source, String applicability);

    Optional<LockedVoice> lockVoice(UUID organization, UUID id);

    /** A received VOC (state RECEIVED, PII pending) pointing at its raw text file and source dataset. */
    void createVoice(SessionContext s, UUID id, UUID department, String channel, String externalId, byte[] hash,
                     IntakeChange.Intake input, String blob, UUID dataset);

    UUID addTaskReference(IssueCollaboration.Task task, UUID actor, IssueCollaboration.Reference reference, byte[] policyHash);

    void verifyOutcome(UUID version, UUID actor);

    /** Issues whose knowledge draft is this version no longer ask for knowledge (the draft was rejected). */
    java.util.List<UUID> clearKnowledgeRequests(UUID version);




}
