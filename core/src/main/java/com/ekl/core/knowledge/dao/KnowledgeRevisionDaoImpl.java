// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 개정 전 조회만 하는 QueryDao(개정 판 쓰기는 KnowledgeDao)
package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.QueryDao;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class KnowledgeRevisionDaoImpl extends QueryDao implements KnowledgeRevisionDao {

    KnowledgeRevisionDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<UUID> openVersion(UUID knowledge) {
        return sql("""
                select id from knowledge.knowledge_versions where knowledge_id = :id and state in ('DRAFT','REVIEW')
                """).param("id", knowledge).query(UUID.class).optional();
    }

}
