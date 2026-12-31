// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.issue.controller;

import java.util.List;

/** IssueWorkspace.Detail의 응답 JSON 모양(칸·이름 같음). */
record IssueWorkspaceDetailResponse(IssueWorkspaceRowResponse issue,
                                    String cleanText,
                                    String productCode,
                                    String urgencyHint,
                                    long rowVersion,
                                    IssueWorkspaceProposalResponse proposal,
                                    String department,
                                    String type,
                                    String urgency,
                                    String closeNote,
                                    IssueWorkspaceDecisionResponse decision,
                                    IssueWorkspaceOutcomeResponse outcome,
                                    List<IssueWorkspaceLinkResponse> links,
                                    boolean pendingTasks,
                                    boolean knowledgeRequested,
                                    boolean canTriage,
                                    boolean canReadRaw,
                                    boolean canDecide,
                                    boolean canLink,
                                    boolean canDraftKnowledge) {
}
