// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S018] 2026-11-29 지식 상신 회수
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.knowledge.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.knowledge.KnowledgeReview;

public interface KnowledgeReviewBlo {
    UUID submit(SessionContext session, UUID knowledge, UUID version, KnowledgeReview.Submit input);

    KnowledgeReview.LinePreview linePreview(SessionContext session, UUID knowledge, UUID version);
    long withdraw(SessionContext session, UUID knowledge, UUID version, KnowledgeReview.Submit input);
    CommandResult decide(SessionContext session, UUID step, String key, KnowledgeReview.Decision input);
    KnowledgeReview.Step step(SessionContext session, UUID version);
}
