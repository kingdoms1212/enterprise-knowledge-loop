// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue;

import java.util.UUID;

public record IssueSummary(UUID id, String title, String state, String closeType) {
}
