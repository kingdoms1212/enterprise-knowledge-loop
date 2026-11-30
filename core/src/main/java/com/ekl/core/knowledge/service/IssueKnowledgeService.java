// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.knowledge.service;

import java.util.Optional;
import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.dao.IssueKnowledgeDao.RequestedDraft;

public interface IssueKnowledgeService {
    NewKnowledge.Created create(RequestActor actor, UUID issueId, String key, IssueKnowledge input);

    /** Next Case whose AI knowledge setting asked for a draft at close time. */
    Optional<RequestedDraft> nextRequested();
    void draftRequested(RequestedDraft request);
    void failRequested(UUID event, String code);
}
