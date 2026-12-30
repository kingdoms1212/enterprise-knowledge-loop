// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 IssueDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.core.issue;

import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.IssueSummary;
import com.ekl.core.issue.TriagedIssue;
import com.ekl.core.knowledge.dao.IssueKnowledgeDao;
import com.ekl.framework.dao.TableDao;
import com.ekl.framework.session.SessionContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record LockedIssue(UUID department, String state, UUID decision, boolean knowledgeRequested, long version) {
}
