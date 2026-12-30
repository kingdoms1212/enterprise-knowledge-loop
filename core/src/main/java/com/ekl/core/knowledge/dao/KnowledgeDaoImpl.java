// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
package com.ekl.core.knowledge.dao;

import com.ekl.core.knowledge.KnowledgeVersionSummary;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class KnowledgeDaoImpl extends BaseDao<KnowledgeVersionSummary> implements KnowledgeDao {
    KnowledgeDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("knowledge.knowledge_versions", KnowledgeVersionSummary.class).secured());
    }
}
