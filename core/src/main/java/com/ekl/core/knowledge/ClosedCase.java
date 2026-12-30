// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 IssueKnowledgeDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.core.knowledge;

import com.ekl.common.support.RequestedDraft;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.framework.session.SessionContext;
import java.util.Optional;
import java.util.UUID;

public record ClosedCase(String title, UUID id, UUID handler, UUID department, Integer classification, long revision, String state,
                  String closeType, String note, UUID decision, UUID outcome, String result,
                  String summary, String applicability, String limitations) {}
