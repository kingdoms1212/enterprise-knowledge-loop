// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S090] 2026-12-30 Base 구조(BaseDao) 상속: 표 정보와 기본 SQL
// [S091] 2026-12-30 표 소유: 문서 분석 입력 조회만 하는 QueryDao(결과 기록은 DocumentDao, 대기열은 OutboxDao)
package com.ekl.core.job.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.support.DocumentOutboxJob;
import com.ekl.framework.dao.QueryDao;
import com.ekl.core.job.JobSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DocumentParseJobDaoImpl extends QueryDao implements DocumentParseJobDao {

    DocumentParseJobDaoImpl(JdbcClient jdbc) {
        super(jdbc);
    }

    @Override
    public Optional<DocumentOutboxJob.Input> input(DocumentOutboxJob job) {
        return sql("""
                select v.blob_key, v.mime, v.sha256 from intake.document_versions v
                join intake.documents d on d.id = v.document_id
                join intake.blobs b on b.blob_key = v.blob_key
                where v.id = :version and d.id = :document and d.disposed_at is null
                  and v.parse_status = 'PENDING' and b.state = 'ACTIVE' and b.zone = 'QUARANTINE'
                """).param("document", job.document()).param("version", job.version())
                .query((row, index) -> new DocumentOutboxJob.Input(row.getString(1), row.getString(2),
                        row.getBytes(3))).optional();
    }

}
