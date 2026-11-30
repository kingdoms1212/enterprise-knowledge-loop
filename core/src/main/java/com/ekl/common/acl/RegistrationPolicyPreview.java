// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
package com.ekl.common.acl;

import java.util.List;

public record RegistrationPolicyPreview(String origin, String sourceName, int classificationLevel,
                                        String sharingScope, List<RuleSummary> rules) {
    public RegistrationPolicyPreview {
        rules = List.copyOf(rules);
    }

    public record RuleSummary(String action, String effect) {
    }
}
