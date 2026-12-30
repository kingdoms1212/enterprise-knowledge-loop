// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
// [S090] 2026-12-30 받는 사람마다의 저장점(NESTED)을 Service로: BLO는 트랜잭션을 열지 않음
package com.ekl.core.distribution.blo;

import java.util.List;
import java.util.Optional;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.support.dao.OutboxDao;
import com.ekl.core.distribution.dao.DistributionDao;
import com.ekl.core.distribution.DistributionRecipient;
import com.ekl.core.distribution.DistributionWork;
import org.springframework.stereotype.Component;

@Component
class DistributionDeliveryBloImpl implements DistributionDeliveryBlo {
    private final DistributionDao dao;
    private final AuthorizationBlo authorization;
    private final CommandBlo commands;
    private final OutboxDao jobs;

    DistributionDeliveryBloImpl(DistributionDao dao, AuthorizationBlo authorization, CommandBlo commands,
                                OutboxDao jobs) {
        this.dao = dao;
        this.jobs = jobs;
        this.authorization = authorization;
        this.commands = commands;
    }

    @Override
    public Optional<DistributionWork> next() {
        return dao.nextReady();
    }

    @Override
    public Optional<List<DistributionRecipient>> start(DistributionWork work) {
        commands.lockWork(work.organizationId());
        return dao.lockReady(work) ? Optional.of(dao.candidates(work)) : Optional.empty();
    }

    @Override
    public boolean readable(DistributionWork work, DistributionRecipient recipient) {
        var read = authorization.checkRead(recipient.context(), work.versionId(), "KNOWLEDGE_VERSION");
        return read.allowed() && !read.emergency();
    }

    @Override
    public void deliverTo(DistributionWork work, DistributionRecipient recipient) {
        dao.deliver(work, recipient);
    }

    @Override
    public void failRecipient(DistributionWork work, DistributionRecipient recipient, String error) {
        dao.failRecipient(work, recipient, error);
    }

    @Override
    public void finish(DistributionWork work) {
        dao.finish(work);
        jobs.succeedDistribution(work.eventId());
    }

    @Override
    public void fail(DistributionWork work, String code) {
        jobs.failDistribution(work.eventId(), code);
    }
}
