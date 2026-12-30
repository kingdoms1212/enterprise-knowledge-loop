// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
package com.ekl.core.issue.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.issue.IssueWorkspace;

public interface IssueWorkspaceDao {
    /** One list page the READ filter allows, by id after {@code after}. */
    List<IssueWorkspace.Row> page(UUID organization, com.ekl.framework.dao.ReadAccess read, UUID after, int limit);


    Optional<DetailRow> findDetail(ResourceReadScope scope);

    /** Active links of the issue in both directions, before the reader filter. */
    List<IssueWorkspace.Link> links(UUID organization, UUID issue);

    Optional<RawInput> rawInput(ResourceReadScope scope);

    /** Recent cleaned issues of the organization except this one, before the reader filter. */
    List<SimilarInput> similarPool(UUID organization, UUID issue, int limit);

    record SimilarInput(IssueWorkspace.Row row, String text) {
    }

    record DetailRow(IssueWorkspace.Row issue, String cleanText, String productCode, String urgencyHint,
                     long rowVersion, IssueWorkspace.Proposal proposal, UUID departmentId, String department,
                     String type, String urgency, String closeNote, IssueWorkspace.Decision decision,
                     IssueWorkspace.Outcome outcome, boolean pendingTasks, UUID handler, boolean knowledgeRequested) {
    }

    /** Titles of published knowledge versions, for references the reader may open. */
    List<IssueWorkspace.Reference> knowledgeTitles(UUID organization, List<UUID> versions);

    record RawInput(String title, String blob, byte[] checksum) {
    }
}
