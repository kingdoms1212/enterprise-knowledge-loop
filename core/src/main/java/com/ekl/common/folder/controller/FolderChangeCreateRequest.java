// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.common.folder.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;

/** FolderChange.Create의 요청 JSON 모양(칸·이름 같음). */
record FolderChangeCreateRequest(@JsonProperty("owner_department_id") UUID department,
                                 @JsonProperty("parent_id") UUID parent,
                                 String name,
                                 @JsonProperty("classification_level") Integer classification) {
}
