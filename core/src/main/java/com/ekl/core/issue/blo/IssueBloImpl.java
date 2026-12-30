// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
package com.ekl.core.issue.blo;

import com.ekl.core.issue.IssueSummary;
import com.ekl.core.issue.dao.IssueDao;
import com.ekl.framework.blo.BaseBlo;
import org.springframework.stereotype.Component;

@Component
class IssueBloImpl extends BaseBlo<IssueSummary> implements IssueBlo {
    IssueBloImpl(IssueDao dao) {
        super(dao);
    }
}
