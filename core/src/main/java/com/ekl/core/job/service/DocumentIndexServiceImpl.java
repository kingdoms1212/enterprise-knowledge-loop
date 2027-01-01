// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S060] 2026-12-09 서비스의 DAO 직접 호출을 BLO로 옮김 (계층 규칙: Service → BLO → DAO)
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.core.job.service;

import java.util.Optional;

import com.ekl.common.support.DocumentOutboxJob;
import com.ekl.core.job.blo.DocumentIndexJobBlo;
import org.springframework.stereotype.Service;

@Service
class DocumentIndexServiceImpl implements DocumentIndexService {
    private final DocumentIndexJobBlo jobs;

    DocumentIndexServiceImpl(DocumentIndexJobBlo jobs) {
        this.jobs = jobs;
    }

    @Override
    public Optional<DocumentOutboxJob> claim(String eventType) {
        return jobs.claim(eventType, false);
    }

    @Override
    public Optional<DocumentOutboxJob> claimKnowledge(String eventType) {
        return jobs.claim(eventType, true);
    }

    @Override
    public void handle(DocumentOutboxJob job, String eventType) {
        jobs.handle(job, eventType, false);
    }

    @Override
    public void handleKnowledge(DocumentOutboxJob job, String eventType) {
        jobs.handle(job, eventType, true);
    }

    @Override
    public void retry(DocumentOutboxJob job) {
        jobs.retry(job);
    }
}
