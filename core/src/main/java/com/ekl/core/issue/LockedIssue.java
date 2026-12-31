// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 IssueDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.core.issue;

import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.IssueSummary;
import com.ekl.core.issue.TriagedIssue;
import com.ekl.framework.dao.TableDao;
import com.ekl.framework.session.SessionContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record LockedIssue(UUID department, String state, UUID decision, boolean knowledgeRequested, long version) {
}
