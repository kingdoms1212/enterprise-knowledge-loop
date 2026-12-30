// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S073] 2026-12-28 AI 초안 원안: 작업 임대, 이슈 기록 자료, AI 결과 기록과 초안 출처
package com.ekl.core.knowledge.dao;

import com.ekl.core.knowledge.IssueKnowledgeMaterial;
import com.ekl.common.support.RequestedDraft;
import java.util.Optional;
import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;

public interface IssueKnowledgeDao {
    Optional<NewKnowledge.Created> draft(UUID id);
    /** The cleaned VOC and the current decision of the issue, the material of the AI draft with the outcome. */
    IssueKnowledgeMaterial material(UUID issue, UUID decision);
    Optional<UUID> organization(UUID issueId);
    Optional<SessionContext> handlerSession(UUID organization, UUID department, UUID handler);

}
