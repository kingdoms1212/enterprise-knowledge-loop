// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.issue.controller;

import java.util.List;

/** IssueWorkspace.Proposal의 응답 JSON 모양(칸·이름 같음). */
record IssueWorkspaceProposalResponse(String type,
                                      String urgency,
                                      String department,
                                      String mode,
                                      List<String> relatedDepartments,
                                      List<IssueWorkspaceReferenceResponse> references,
                                      String reason,
                                      boolean manualCheck,
                                      String promptVersion) {
}
