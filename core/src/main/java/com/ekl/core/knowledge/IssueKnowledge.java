// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.knowledge;

import com.fasterxml.jackson.annotation.JsonProperty;

public record IssueKnowledge(String title, String applicability,
                            @JsonProperty("expected_version") Long expectedVersion) {
    /** Marks a draft section the drafter must complete before submitting. */
    public static final String PLACEHOLDER = "[작성 필요]";
}
