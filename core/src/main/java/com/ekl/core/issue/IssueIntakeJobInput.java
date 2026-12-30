// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 IssueIntakeJobDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.core.issue;

import com.ekl.common.support.OutboxLease;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record IssueIntakeJobInput(UUID organization, String title, String blob, byte[] hash, UUID department, String urgency) {}
