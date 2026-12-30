// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 IssueWorkspaceDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.core.issue;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueWorkspace;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record DetailRow(IssueWorkspace.Row issue, String cleanText, String productCode, String urgencyHint,
                 long rowVersion, IssueWorkspace.Proposal proposal, UUID departmentId, String department,
                 String type, String urgency, String closeNote, IssueWorkspace.Decision decision,
                 IssueWorkspace.Outcome outcome, boolean pendingTasks, UUID handler, boolean knowledgeRequested) {
}
