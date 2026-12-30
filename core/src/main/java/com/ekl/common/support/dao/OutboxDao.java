// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 작업 대기열(ops.outbox)의 유일한 쓰기 DAO(넣기·작업 잡기·끝내기·다시 넣기)
package com.ekl.common.support.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.common.support.DocumentOutboxJob;
import com.ekl.common.support.OutboxEvent;
import com.ekl.common.support.OutboxLease;
import com.ekl.common.support.RequestedDraft;

/**
 * The owner of the job queue {@code ops.outbox}: every enqueue, lease, finish and retry of a job is here. Workers
 * of each kind (parse, index, distribution, knowledge draft, issue intake) call it from their BLO.
 */
public interface OutboxDao {
    UUID enqueue(String aggregateType, UUID aggregateId, long revision, String event, UUID actor, UUID version);

    /** Leases the next document job of {@code eventType} (60 seconds). */
    Optional<DocumentOutboxJob> claim(String eventType);

    /** Leases the next knowledge version job of {@code eventType}. */
    Optional<DocumentOutboxJob> claimKnowledge(String eventType);

    /** Locks the job while this worker still holds its lease. */
    boolean lockLease(DocumentOutboxJob job);

    void finish(DocumentOutboxJob job, String state, String error);

    /** Locks the job row; empty when there is none. */
    Optional<OutboxEvent> lock(UUID eventId);

    /** A failed job runs again from its first attempt (manual retry). */
    void requeue(UUID eventId);

    Optional<OutboxLease> claimVoiceIntake();

    boolean lockVoiceLease(OutboxLease event);

    void finishVoiceIntake(OutboxLease event, String status, String error);

    void retryVoiceIntakeLater(OutboxLease event, String error);

    /** Takes the next requested draft for a while (RUNNING with a lease); an expired lease may be taken over. */
    Optional<RequestedDraft> claimKnowledgeDraft();

    /** Locks the job if this server still holds its lease. */
    boolean lockKnowledgeDraftLease(RequestedDraft request);

    void finishKnowledgeDraft(UUID event);

    void failKnowledgeDraft(UUID event, String code);

    /** Requested knowledge drafts of the issue that have not run are done (the handler asked for one again). */
    void completeKnowledgeDraftRequests(UUID issue);

    /** The distribution delivery job is done (every recipient was tried). */
    void succeedDistribution(UUID event);

    /** The distribution delivery job failed; it waits and runs again until its attempts are used up. */
    void failDistribution(UUID event, String code);

    void enqueuePipelineReindex(SessionContext session);

    /** Index jobs that build revisions with a candidate pipeline next to the active index (never published). */
    void enqueueCandidateIndex(SessionContext session, UUID version);
}
