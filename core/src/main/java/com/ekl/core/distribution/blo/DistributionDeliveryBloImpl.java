// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
package com.ekl.core.distribution.blo;

import java.util.Optional;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.support.service.CommandService;
import com.ekl.core.distribution.dao.DistributionDeliveryDao;
import com.ekl.core.distribution.dao.DistributionDeliveryDao.Work;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class DistributionDeliveryBloImpl implements DistributionDeliveryBlo {
    private final DistributionDeliveryDao dao;
    private final AuthorizationService authorization;
    private final CommandService commands;
    private final TransactionTemplate savepoint;

    DistributionDeliveryBloImpl(DistributionDeliveryDao dao, AuthorizationService authorization, CommandService commands,
                                PlatformTransactionManager transactions) {
        this.dao = dao;
        this.authorization = authorization;
        this.commands = commands;
        this.savepoint = new TransactionTemplate(transactions);
        this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    }

    @Override
    public Optional<Work> next() {
        return dao.nextReady();
    }

    /**
     * Delivers one distribution to every current reader. A failure for one recipient is rolled back to its savepoint
     * and recorded as a FAILED delivery so a redelivery can target only that recipient.
     */
    @Override
    public boolean deliver(Work work) {
        commands.lockWork(work.organizationId());
        if (!dao.lockReady(work)) {
            return false;
        }
        for (var recipient : dao.candidates(work)) {
            var read = authorization.checkRead(recipient.context(), work.versionId(), "KNOWLEDGE_VERSION");
            if (!read.allowed() || read.emergency()) {
                continue;
            }
            try {
                savepoint.executeWithoutResult(status -> dao.deliver(work, recipient));
            } catch (RuntimeException failure) {
                dao.failRecipient(work, recipient, failure.getClass().getSimpleName());
            }
        }
        dao.finish(work);
        return true;
    }

    @Override
    public void fail(Work work, String code) {
        dao.failWork(work, code);
    }
}
