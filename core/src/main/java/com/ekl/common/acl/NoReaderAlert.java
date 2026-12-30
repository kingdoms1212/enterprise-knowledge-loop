// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 읽는 사람 없음 경보(iam.no_reader_alerts) 한 줄
package com.ekl.common.acl;

import java.util.UUID;

/** An open or resolved alert that a resource in force has no reader. */
public record NoReaderAlert(UUID id, UUID organizationId, UUID resourceId, String state) {
}
