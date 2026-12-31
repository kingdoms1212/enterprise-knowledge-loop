// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.common.organization.controller;

import java.time.OffsetDateTime;
import java.util.UUID;

/** DepartmentSuccession.Event의 응답 JSON 모양(칸·이름 같음). */
record DepartmentSuccessionEventResponse(UUID id,
                                         UUID source,
                                         UUID successor,
                                         UUID author,
                                         String state,
                                         long version,
                                         OffsetDateTime effectiveAt,
                                         Integer resources,
                                         Integer highClass,
                                         String impactHash) {
}
