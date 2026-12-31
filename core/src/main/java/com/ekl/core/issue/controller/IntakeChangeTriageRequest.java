// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.issue.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.UUID;

/** IntakeChange.Triage의 요청 JSON 모양(칸·이름 같음). */
record IntakeChangeTriageRequest(@JsonProperty("type_final") String type,
                                 @JsonProperty("urgency_final") String urgency,
                                 @JsonProperty("primary_department_id") UUID department,
                                 @JsonProperty("handler_id") UUID handler,
                                 @JsonProperty("related_department_ids") List<UUID> relatedDepartments,
                                 @JsonProperty("override_reason") String overrideReason,
                                 @JsonProperty("expected_version") Long expectedVersion) {
}
