// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 모델 분류 제안을 트랜잭션 밖으로: 짧은 트랜잭션 두 개 사이에서 모델을 부른다
// [S108] 2027-01-01 TransactionTemplate 흐름은 IssueIntakeJobFlow로, 여기는 단계마다 Service 트랜잭션
package com.ekl.core.issue.service;

import java.util.Optional;

import com.ekl.core.issue.IssueIntakeJobOutcome;
import com.ekl.core.issue.IssueIntakeJobPrepared;
import com.ekl.core.issue.IssueIntakeJobWork;
import com.ekl.core.issue.blo.IssueIntakeJobBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueIntakeJobServiceImpl implements IssueIntakeJobService {
    private final IssueIntakeJobBlo blo;

    IssueIntakeJobServiceImpl(IssueIntakeJobBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional
    public Optional<IssueIntakeJobPrepared> prepare() {
        return blo.prepare();
    }

    @Override
    @Transactional
    public void complete(IssueIntakeJobWork work, IssueIntakeJobOutcome outcome) {
        blo.complete(work, outcome);
    }
}
