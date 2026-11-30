// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.core.knowledge.blo;

import java.util.Optional;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import com.ekl.core.knowledge.dao.KnowledgeDao;
import com.ekl.framework.blo.BaseBlo;
import org.springframework.stereotype.Component;

@Component
class KnowledgeBloImpl extends BaseBlo<KnowledgeVersionSummary, ResourceReadScope> implements KnowledgeBlo {
    private final KnowledgeDao dao;

    KnowledgeBloImpl(KnowledgeDao dao) {
        super(ResourceReadScope::resourceId);
        this.dao = dao;
    }

    @Override
    protected Optional<KnowledgeVersionSummary> load(ResourceReadScope scope) {
        return dao.findReadable(scope);
    }
}
