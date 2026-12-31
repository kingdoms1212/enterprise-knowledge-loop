// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 IssueIntakeJobBlo 안의 중첩 타입을 모델 패키지로(flow가 BLO 타입을 보지 않게)
package com.ekl.core.issue;

import java.util.UUID;

/** Type, urgency and main department by the keyword rule: what a person sees when no model answered. */
public record IssueIntakeJobRule(String type, String urgency, UUID department) {
}
