// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
package com.ekl.core.knowledge.blo;

import com.ekl.core.knowledge.KnowledgeVersionSummary;
import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.framework.blo.BaseBlo;
import org.springframework.stereotype.Component;

@Component
class KnowledgeBloImpl extends BaseBlo<KnowledgeVersionSummary> implements KnowledgeBlo {
    KnowledgeBloImpl(KnowledgeDao dao) {
        super(dao);
    }
}
