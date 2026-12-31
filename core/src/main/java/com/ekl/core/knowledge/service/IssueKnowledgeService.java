// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S108] 2027-01-01 초안 작업 순서와 모델 호출은 IssueKnowledgeDraftFlow로, 여기는 단계마다 짧은 트랜잭션
package com.ekl.core.knowledge.service;

import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import java.util.Optional;

import com.ekl.common.support.RequestedDraft;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.IssueKnowledgeDraftOutcome;
import com.ekl.core.knowledge.IssueKnowledgeDraftWork;
import com.ekl.core.knowledge.NewKnowledge;

public interface IssueKnowledgeService {
    NewKnowledge.Created create(RequestActor actor, UUID issueId, String key, IssueKnowledge input);

    /** [S073] The draft jobs, each step its own short transaction; the order and the model call are the flow's. */
    Optional<RequestedDraft> nextRequested();

    /** Null when the job finished here (draft exists, or the template draft was made). */
    IssueKnowledgeDraftWork prepareRequested(RequestedDraft request);

    void completeRequested(IssueKnowledgeDraftWork work, IssueKnowledgeDraftOutcome outcome);

    /** A failed step is recorded on the outbox event, which keeps its claim. */
    void failRequested(UUID event, String code);
}
