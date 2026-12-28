// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 모델 분류 제안을 트랜잭션 밖으로: 짧은 트랜잭션 두 개 사이에서 모델을 부른다
package com.ekl.core.issue.service;

import com.ekl.core.issue.blo.IssueIntakeJobBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cleaning and the rule result in one transaction, the model call with no transaction, connection or lock, and the
 * suggestion in a second transaction that first checks this server still holds the job (12-26 search gate, same idea).
 */
@Service
class IssueIntakeJobServiceImpl implements IssueIntakeJobService {
    private final IssueIntakeJobBlo blo;
    private final TransactionTemplate transaction;

    IssueIntakeJobServiceImpl(IssueIntakeJobBlo blo, PlatformTransactionManager transactions) {
        this.blo = blo;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Override
    public boolean processNext() {
        var prepared = transaction.execute(status -> blo.prepare());
        if (prepared == null || prepared.isEmpty()) return false;
        var work = prepared.get().work();
        if (work == null) return true;
        var outcome = blo.suggest(work);
        transaction.executeWithoutResult(status -> blo.complete(work, outcome));
        return true;
    }
}
