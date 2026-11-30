// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S022] 2026-11-29 배포 대상 미리보기
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
package com.ekl.core.distribution.service;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.support.CommandResult;
import com.ekl.core.distribution.DistributionPlan;
import com.ekl.core.distribution.DistributionPreview;
import com.ekl.core.distribution.blo.DistributionCommandBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DistributionCommandServiceImpl implements DistributionCommandService {
    private final DistributionCommandBlo blo;

    DistributionCommandServiceImpl(DistributionCommandBlo blo) {
        this.blo = blo;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<com.ekl.core.distribution.dao.DistributionCommandDao.TargetDepartmentNode> departments(
            RequestActor actor) {
        return blo.departments(actor);
    }

    @Override
    @Transactional
    public DistributionPreview.Result preview(RequestActor actor, DistributionPreview.Request input) {
        return blo.preview(actor, input);
    }

    @Override
    @Transactional
    public CommandResult create(RequestActor actor, String key, DistributionPlan input) {
        return blo.create(actor, key, input);
    }

    @Override
    @Transactional
    public CommandResult redeliver(RequestActor actor, UUID id, String key) {
        return blo.redeliver(actor, id, key);
    }

    @Override
    @Transactional
    public OffsetDateTime acknowledge(RequestActor actor, UUID id) {
        return blo.acknowledge(actor, id);
    }

    @Override
    @Transactional
    public void planAutomatic(SessionContext session, UUID version, UUID department, String reason) {
        blo.planAutomatic(session, version, department, reason);
    }

    @Override
    @Transactional
    public UUID queueAutomatic(SessionContext session, UUID version) {
        return blo.queueAutomatic(session, version);
    }

    @Override
    @Transactional
    public void withdrawVersion(SessionContext session, UUID version) {
        blo.withdrawVersion(session, version);
    }
}
