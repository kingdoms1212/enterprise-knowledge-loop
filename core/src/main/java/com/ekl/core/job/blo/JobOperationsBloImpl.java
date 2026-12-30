// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
package com.ekl.core.job.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.job.JobOperations;
import com.ekl.core.job.dao.JobOperationsDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class JobOperationsBloImpl implements JobOperationsBlo {
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final JobOperationsDao dao;

    JobOperationsBloImpl(LoginService login, AuthorizationService auth, CommandService commands, JobOperationsDao dao) {
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
    }

    @Override
    public boolean available(RequestActor actor) {
        var session = login.current(actor);
        return auth.hasRole(session, "RETRY_JOB", null) || auth.hasRole(session, "DISTRIBUTE", null)
                || auth.hasRole(session, "MANAGE_POLICY", null) || auth.hasRole(session, "MANAGE_PIPELINE", null)
                || auth.hasRole(session, "MANAGE_IDENTITY", null) || auth.hasRole(session, "DOCUMENT_MANAGE", null);
    }

    @Override
    public JobOperations.Dashboard dashboard(RequestActor actor) {
        var session = login.current(actor);
        boolean retry = auth.hasRole(session, "RETRY_JOB", null);
        boolean distribute = auth.hasRole(session, "DISTRIBUTE", null);
        if (!retry && !distribute) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var jobs = retry ? dao.recent(session.organizationId()).stream()
                .filter(job -> authorized(session, job.resourceId(), job.resourceType(), "READ")).toList() : List.<JobOperations.Job>of();
        var distributions = distribute ? dao.distributions(session.organizationId()).stream()
                .filter(item -> authorized(session, item.version(), "KNOWLEDGE_VERSION", "DISTRIBUTE")).toList()
                : List.<JobOperations.Distribution>of();
        return new JobOperations.Dashboard(jobs, distributions, retry);
    }

    @Override
    public JobOperations.Job find(RequestActor actor, UUID id) {
        var session = requireRetryRole(actor);
        return dao.find(session.organizationId(), id, false)
                .filter(job -> authorized(session, job.resourceId(), job.resourceType(), "READ"))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Override
    public CommandResult retry(RequestActor actor, UUID id, String key, JobOperations.Retry request) {
        var session = requireRetryRole(actor);
        var reason = CommandRules.required(request.reason(), 1000);
        commands.lockWork(session.organizationId());
        var job = dao.find(session.organizationId(), id, false)
                .filter(candidate -> authorized(session, candidate.resourceId(), candidate.resourceType(), "READ"))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String writePermission = "DOCUMENT".equals(job.resourceType()) ? "DOCUMENT_MANAGE" : "WRITE";
        if (!authorized(session, job.resourceId(), job.resourceType(), writePermission)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return commands.once(session, "POST /jobs/" + id + "/retry", key, CommandRules.digest(reason), 202, () -> {
            if (!"FAILED".equals(job.state()) || dao.find(session.organizationId(), id, true)
                    .filter(current -> "FAILED".equals(current.state())).isEmpty() || !dao.resetSource(job)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            dao.requeue(session, id, reason);
            return new CommandResult(job.resourceId(), id, null);
        });
    }

    private boolean authorized(SessionContext session, UUID id, String type, String permission) {
        var decision = auth.check(session, id, type, permission);
        return decision.allowed() && !decision.emergency();
    }

    private SessionContext requireRetryRole(RequestActor actor) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "RETRY_JOB", null)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return session;
    }
}
