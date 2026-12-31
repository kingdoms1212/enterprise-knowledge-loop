// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S073] 2026-12-28 AI 초안: 짧은 트랜잭션 사이에서 모델을 부른다
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S108] 2027-01-01 TransactionTemplate 흐름은 IssueKnowledgeDraftFlow로, 단계마다 Service 트랜잭션
package com.ekl.core.knowledge.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.support.RequestedDraft;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.IssueKnowledgeDraftOutcome;
import com.ekl.core.knowledge.IssueKnowledgeDraftWork;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.blo.IssueKnowledgeBlo;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueKnowledgeServiceImpl implements IssueKnowledgeService {
    private final CurrentSession sessions;
    private final IssueKnowledgeBlo blo;

    IssueKnowledgeServiceImpl(IssueKnowledgeBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional
    public NewKnowledge.Created create(RequestActor actor, UUID issueId, String key, IssueKnowledge input) {
        return blo.create(sessions.current(actor), issueId, key, input);
    }

    @Override
    @Transactional
    public Optional<RequestedDraft> nextRequested() {
        return blo.nextRequested();
    }

    @Override
    @Transactional
    public IssueKnowledgeDraftWork prepareRequested(RequestedDraft request) {
        return blo.prepareRequested(request);
    }

    @Override
    @Transactional
    public void completeRequested(IssueKnowledgeDraftWork work, IssueKnowledgeDraftOutcome outcome) {
        blo.completeRequested(work, outcome);
    }

    @Override
    @Transactional
    public void failRequested(UUID event, String code) {
        blo.failRequested(event, code);
    }
}
