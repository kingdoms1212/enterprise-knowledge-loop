// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.service;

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
    public boolean processNext() {
        return blo.processNext();
    }
}
