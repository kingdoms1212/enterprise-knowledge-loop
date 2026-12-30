// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S018] 2026-11-29 지식 상신 회수
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
package com.ekl.core.knowledge.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.knowledge.KnowledgeReview;

public interface KnowledgeReviewService {
    UUID submit(RequestActor actor, UUID knowledge, UUID version, KnowledgeReview.Submit input);

    KnowledgeReview.LinePreview linePreview(RequestActor actor, UUID knowledge, UUID version);
    long withdraw(RequestActor actor, UUID knowledge, UUID version, KnowledgeReview.Submit input);
    CommandResult decide(RequestActor actor, UUID step, String key, KnowledgeReview.Decision input);
}
