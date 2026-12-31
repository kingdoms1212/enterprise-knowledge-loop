// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S022] 2026-11-29 배포 대상 미리보기
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession), 잠금은 CommandBlo로
// [S107] 2027-01-01 배포 객체별 Service 하나로(DistributionService·DistributionService를 묶음), 기본 조회는 BaseService
package com.ekl.core.distribution.service;

import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.distribution.DistributionInbox;
import com.ekl.core.distribution.DistributionPlan;
import com.ekl.core.distribution.DistributionPreview;
import com.ekl.core.distribution.DistributionSummary;
import com.ekl.core.distribution.blo.DistributionBlo;
import com.ekl.core.distribution.blo.DistributionCommandBlo;
import com.ekl.core.distribution.blo.DistributionInboxBlo;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.service.BaseServiceImpl;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DistributionServiceImpl extends BaseServiceImpl<DistributionSummary, DistributionBlo> implements DistributionService {
    private final DistributionCommandBlo distributions;
    private final CommandBlo commands;
    private final DistributionInboxBlo inbox;

    DistributionServiceImpl(CurrentSession sessions, DistributionBlo blo, DistributionCommandBlo distributions,
                            CommandBlo commands, DistributionInboxBlo inbox) {
        super(sessions, blo);
        this.distributions = distributions;
        this.commands = commands;
        this.inbox = inbox;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<com.ekl.core.distribution.TargetDepartmentNode> departments(
            RequestActor actor) {
        return distributions.departments(session(actor));
    }

    @Override
    @Transactional
    public DistributionPreview.Result preview(RequestActor actor, DistributionPreview.Request input) {
        return distributions.preview(session(actor), input);
    }

    @Override
    @Transactional
    public CommandResult create(RequestActor actor, String key, DistributionPlan input) {
        return distributions.create(session(actor), key, input);
    }

    @Override
    @Transactional
    public CommandResult redeliver(RequestActor actor, UUID id, String key) {
        return distributions.redeliver(session(actor), id, key);
    }

    @Override
    @Transactional
    public OffsetDateTime acknowledge(RequestActor actor, UUID id) {
        return distributions.acknowledge(session(actor), id);
    }

    @Override
    @Transactional(readOnly = true)
    public CursorPage<DistributionInbox.Item> list(RequestActor actor, String cursor, int limit) {
        var entry = actor.context() == null ? session(actor) : actor.context();
        commands.lockOrganizationForQuery(entry.organizationId());
        return inbox.list(session(actor), cursor, limit);
    }
}
