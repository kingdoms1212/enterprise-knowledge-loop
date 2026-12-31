// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.job.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.job.JobOperations;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.document.dao.DocumentDao;
import com.ekl.common.support.dao.OutboxDao;
import com.ekl.core.issue.dao.IssueDao;
import com.ekl.core.job.dao.JobOperationsDao;
import org.springframework.stereotype.Component;

@Component
class JobOperationsBloImpl implements JobOperationsBlo {
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final JobOperationsDao dao;
    private final OutboxDao outbox;
    private final DocumentDao documents;
    private final IssueDao issues;
    private final AuditDao audit;

    JobOperationsBloImpl(AuthorizationBlo auth, CommandBlo commands, JobOperationsDao dao, OutboxDao outbox,
                         DocumentDao documents, IssueDao issues, AuditDao audit) {
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.outbox = outbox;
        this.documents = documents;
        this.issues = issues;
        this.audit = audit;
    }

    @Override
    public boolean available(SessionContext session) {
        return auth.hasRole(session, "RETRY_JOB", null) || auth.hasRole(session, "DISTRIBUTE", null)
                || auth.hasRole(session, "MANAGE_POLICY", null) || auth.hasRole(session, "MANAGE_PIPELINE", null)
                || auth.hasRole(session, "MANAGE_IDENTITY", null) || auth.hasRole(session, "DOCUMENT_MANAGE", null);
    }

    @Override
    public JobOperations.Dashboard dashboard(SessionContext session) {
        boolean retry = auth.hasRole(session, "RETRY_JOB", null);
        boolean distribute = auth.hasRole(session, "DISTRIBUTE", null);
        if (!retry && !distribute) throw new ForbiddenException();
        var jobs = retry ? dao.recent(session.organizationId()).stream()
                .filter(job -> authorized(session, job.resourceId(), job.resourceType(), "READ")).toList() : List.<JobOperations.Job>of();
        var distributions = distribute ? dao.distributions(session.organizationId()).stream()
                .filter(item -> authorized(session, item.version(), "KNOWLEDGE_VERSION", "DISTRIBUTE")).toList()
                : List.<JobOperations.Distribution>of();
        return new JobOperations.Dashboard(jobs, distributions, retry);
    }

    @Override
    public JobOperations.Job find(SessionContext session, UUID id) {
        requireRetryRole(session);
        return dao.find(session.organizationId(), id)
                .filter(job -> authorized(session, job.resourceId(), job.resourceType(), "READ"))
                .orElseThrow(() -> new NotFoundException());
    }

    @Override
    public CommandResult retry(SessionContext session, UUID id, String key, JobOperations.Retry request) {
        requireRetryRole(session);
        var reason = CommandRules.required(request.reason(), 1000);
        commands.lockWork(session.organizationId());
        var job = dao.find(session.organizationId(), id)
                .filter(candidate -> authorized(session, candidate.resourceId(), candidate.resourceType(), "READ"))
                .orElseThrow(() -> new NotFoundException());
        String writePermission = "DOCUMENT".equals(job.resourceType()) ? "DOCUMENT_MANAGE" : "WRITE";
        if (!authorized(session, job.resourceId(), job.resourceType(), writePermission)) {
            throw new ForbiddenException();
        }
        return commands.once(session, "POST /jobs/" + id + "/retry", key, CommandRules.digest(reason), 202, () -> {
            if (!"FAILED".equals(job.state()) || outbox.lock(id).isEmpty() || dao.find(session.organizationId(), id)
                    .filter(current -> "FAILED".equals(current.state())).isEmpty() || !resetSource(job)) {
                throw new ConflictException();
            }
            outbox.requeue(id);
            audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), "RETRY_JOB", "OUTBOX", id)
                    .reason("MANUAL_RETRY").after("reason", reason));
            return new CommandResult(job.resourceId(), id, null);
        });
    }

    /** The source of a failed job is ready for another attempt (a write only where the job's source failed). */
    private boolean resetSource(JobOperations.Job job) {
        return switch (job.aggregateType() + "/" + job.event()) {
            case "DOCUMENT/ParseRequested" -> documents.resetFailedParse(job.resourceId(), job.version());
            case "DOCUMENT/IndexRequested", "DOCUMENT/PipelineDocumentReindex", "DOCUMENT/CandidateDocumentIndex" ->
                    dao.documentIndexable(job.resourceId(), job.version());
            case "KNOWLEDGE_VERSION/KnowledgeIndexRequested", "KNOWLEDGE_VERSION/PipelineKnowledgeReindex",
                 "KNOWLEDGE_VERSION/CandidateKnowledgeIndex" -> dao.knowledgePublished(job.resourceId());
            case "DISTRIBUTION/DistributionRequested", "DISTRIBUTION/DistributionRedeliveryRequested" ->
                    dao.distributionRetryable(job.id());
            case "ISSUE/KnowledgeDraftRequested" -> dao.knowledgeDraftPending(job.resourceId());
            case "ISSUE/VoiceIntakeRequested" -> issues.resetFailedVoiceIntake(job.resourceId());
            default -> false;
        };
    }

    private boolean authorized(SessionContext session, UUID id, String type, String permission) {
        var decision = auth.check(session, id, type, permission);
        return decision.allowed() && !decision.emergency();
    }

    private SessionContext requireRetryRole(SessionContext session) {
        if (!auth.hasRole(session, "RETRY_JOB", null)) throw new ForbiddenException();
        return session;
    }
}
