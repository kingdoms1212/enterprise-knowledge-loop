// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.retrieval.blo;

import java.util.Objects;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.CommandResult;
import com.ekl.common.support.CommandRules;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.retrieval.PipelineManagement;
import com.ekl.core.retrieval.dao.PipelineManagementDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class PipelineManagementBloImpl implements PipelineManagementBlo {
    private final LoginService login;
    private final AuthorizationService auth;
    private final CommandService commands;
    private final PipelineManagementDao dao;

    PipelineManagementBloImpl(LoginService login, AuthorizationService auth, CommandService commands,
                              PipelineManagementDao dao) {
        this.login = login;
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
    }

    @Override
    public PipelineManagement.Overview overview(RequestActor actor) {
        var session = manager(actor);
        var org = session.organizationId();
        return new PipelineManagement.Overview(dao.active(org).orElse(null), dao.versions(), dao.runs(org), dao.history(org));
    }

    @Override
    public CommandResult change(RequestActor actor, UUID version, String key, boolean rollback, PipelineManagement.Switch input) {
        var session = manager(actor);
        var org = session.organizationId();
        commands.lockOrganization(org);
        var reason = CommandRules.required(input.reason(), 2000);
        var hash = CommandRules.digest(input.run(), reason, input.expectedActive());
        return commands.once(session, "POST /pipelines/" + version + (rollback ? "/rollback" : "/activate"), key, hash, 200, () -> {
            var previous = dao.active(org).orElse(null);
            if (!Objects.equals(previous, input.expectedActive()) || version.equals(previous)) throw conflict();
            if (rollback ? input.run() != null || !dao.wasActivated(org, version)
                    : input.run() == null || !dao.hasGate(org, version, input.run())) throw conflict();
            var transition = dao.switchTo(session, version, previous, input.run(), reason);
            dao.enqueueReindex(session);
            return new CommandResult(transition, null, null);
        });
    }

    private SessionContext manager(RequestActor actor) {
        var session = login.current(actor);
        if (!auth.hasRole(session, "MANAGE_PIPELINE", null)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return session;
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }
}
