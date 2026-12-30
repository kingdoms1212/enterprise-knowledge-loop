// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S073] 2026-12-28 AI 초안 원안: 모델 호출은 트랜잭션 밖, AI 원안과 사람 수정본 분리, 실패 시 재시도·틀 초안
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.knowledge.blo;

import java.util.Optional;
import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.common.support.RequestedDraft;

public interface IssueKnowledgeBlo {
    NewKnowledge.Created create(SessionContext session, UUID issueId, String key, IssueKnowledge input);
    /** Takes the next requested draft with a lease (its own short transaction). */
    Optional<RequestedDraft> nextRequested();
    /**
     * Checks the issue and either finishes the job here (the draft exists, or no AI prompt is set and the template
     * draft is made) and returns null, or returns what the model needs. Runs in a transaction.
     */
    DraftWork prepareRequested(RequestedDraft request);
    /** Asks the model for the draft. No transaction, connection or lock is held while it answers. */
    DraftOutcome generate(DraftWork work);
    /** Stores the AI original and the draft made from it, retries later, or falls back to the template draft. */
    void completeRequested(DraftWork work, DraftOutcome outcome);
    void failRequested(UUID event, String code);

    /** [S073] What the model gets: only the closed issue's own record, read while the issue was locked. */
    record DraftWork(RequestedDraft request, UUID organization, UUID issue, long revision, String prompt,
                     com.ekl.core.ai.KnowledgeDraftPort.Material material) {}

    record DraftOutcome(com.ekl.core.ai.KnowledgeDraftPort.Draft draft, String error, boolean retryable) {}
}
