// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S022] 2026-11-29 배포 대상 미리보기
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.distribution.service;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.distribution.DistributionPlan;
import com.ekl.core.distribution.DistributionPreview;
import com.ekl.core.distribution.blo.DistributionCommandBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DistributionCommandServiceImpl implements DistributionCommandService {
    private final CurrentSession sessions;
    private final DistributionCommandBlo blo;

    DistributionCommandServiceImpl(DistributionCommandBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<com.ekl.core.distribution.TargetDepartmentNode> departments(
            RequestActor actor) {
        return blo.departments(sessions.current(actor));
    }

    @Override
    @Transactional
    public DistributionPreview.Result preview(RequestActor actor, DistributionPreview.Request input) {
        return blo.preview(sessions.current(actor), input);
    }

    @Override
    @Transactional
    public CommandResult create(RequestActor actor, String key, DistributionPlan input) {
        return blo.create(sessions.current(actor), key, input);
    }

    @Override
    @Transactional
    public CommandResult redeliver(RequestActor actor, UUID id, String key) {
        return blo.redeliver(sessions.current(actor), id, key);
    }

    @Override
    @Transactional
    public OffsetDateTime acknowledge(RequestActor actor, UUID id) {
        return blo.acknowledge(sessions.current(actor), id);
    }
}
