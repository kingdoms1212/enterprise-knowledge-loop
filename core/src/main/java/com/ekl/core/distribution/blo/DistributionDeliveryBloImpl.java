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
import com.ekl.core.distribution.dao.DistributionDeliveryDao;
import com.ekl.core.distribution.dao.DistributionDeliveryDao.Recipient;
import com.ekl.core.distribution.dao.DistributionDeliveryDao.Work;
import org.springframework.stereotype.Component;

@Component
class DistributionDeliveryBloImpl implements DistributionDeliveryBlo {
    private final DistributionDeliveryDao dao;
    private final AuthorizationBlo authorization;
    private final CommandBlo commands;

    DistributionDeliveryBloImpl(DistributionDeliveryDao dao, AuthorizationBlo authorization, CommandBlo commands) {
        this.dao = dao;
        this.authorization = authorization;
        this.commands = commands;
    }

    @Override
    public Optional<Work> next() {
        return dao.nextReady();
    }

    @Override
    public Optional<List<Recipient>> start(Work work) {
        commands.lockWork(work.organizationId());
        return dao.lockReady(work) ? Optional.of(dao.candidates(work)) : Optional.empty();
    }

    @Override
    public boolean readable(Work work, Recipient recipient) {
        var read = authorization.checkRead(recipient.context(), work.versionId(), "KNOWLEDGE_VERSION");
        return read.allowed() && !read.emergency();
    }

    @Override
    public void deliverTo(Work work, Recipient recipient) {
        dao.deliver(work, recipient);
    }

    @Override
    public void failRecipient(Work work, Recipient recipient, String error) {
        dao.failRecipient(work, recipient, error);
    }

    @Override
    public void finish(Work work) {
        dao.finish(work);
    }

    @Override
    public void fail(Work work, String code) {
        dao.failWork(work, code);
    }
}
