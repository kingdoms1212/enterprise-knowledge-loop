// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.knowledge;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record NewKnowledge(String title, String kind, String body, @JsonProperty("source_refs") List<Source> sources,
                           @JsonProperty("classification_level") Integer classification,
                           @JsonProperty("acl_id") UUID acl, @JsonProperty("sharing_scope") String sharing) {
    public record Source(@JsonProperty("source_role") String role,
                         @JsonProperty("document_version_id") UUID document,
                         @JsonProperty("issue_id") UUID issueId, @JsonProperty("outcome_id") UUID outcome,
                         @JsonProperty("source_locator") String locator) {
    }

    public record Created(UUID knowledgeId, UUID versionId) {
    }
}
