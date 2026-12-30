// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
package com.ekl.common.organization.service;

import java.util.List;
import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.common.auth.service.LoginService;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.organization.DepartmentSuccession;

import com.ekl.common.organization.blo.DepartmentSuccessionBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
class DepartmentSuccessionServiceImpl implements DepartmentSuccessionService {
    private final DepartmentSuccessionBlo blo;
    private final LoginService login;

    DepartmentSuccessionServiceImpl(DepartmentSuccessionBlo blo, LoginService login) {
        this.blo = blo;
        this.login = login;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DepartmentSuccession.Dashboard list(RequestActor actor) {
        return blo.list(actor);
    }

    @Override
    @Transactional
    public CommandResult create(RequestActor actor, String key, DepartmentSuccession.Create input) {
        return blo.create(actor, key, input);
    }

    @Override
    @Transactional
    public DepartmentSuccession.Event preview(RequestActor actor, UUID id, DepartmentSuccession.Change input) {
        return blo.preview(actor, id, input);
    }

    @Override
    @Transactional
    public DepartmentSuccession.Event approve(RequestActor actor, UUID id, DepartmentSuccession.Approval input) {
        return blo.approve(actor, id, input);
    }

    @Override
    @Transactional
    public DepartmentSuccession.Event apply(RequestActor actor, UUID id, DepartmentSuccession.Change input) {
        var applied = blo.apply(actor, id, input);
        // The source department is closed: its people's sessions (in Redis) are checked again on their next request.
        // After commit, so a request in between cannot confirm the old assignment and hide the change.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                login.recheckDepartment(applied.source());
            }
        });
        return applied;
    }

    @Override
    @Transactional
    public DepartmentSuccession.Event cancel(RequestActor actor, UUID id, DepartmentSuccession.Change input) {
        return blo.cancel(actor, id, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<DepartmentSuccession.Item> items(RequestActor actor, UUID id) {
        return blo.items(actor, id);
    }
}
