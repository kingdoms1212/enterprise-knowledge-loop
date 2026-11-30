// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.organization.service;

import java.util.List;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.common.organization.DepartmentSuccession;

import com.ekl.common.organization.blo.DepartmentSuccessionBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class DepartmentSuccessionServiceImpl implements DepartmentSuccessionService {
    private final DepartmentSuccessionBlo blo;

    DepartmentSuccessionServiceImpl(DepartmentSuccessionBlo blo) {
        this.blo = blo;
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
        return blo.apply(actor, id, input);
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
