// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AssistantBlo 안의 중첩 타입을 같은 BLO 패키지의 top-level 타입으로(도우미 실행 상태가 쓰는 부서 후보)
// [S108] 2027-01-01 실행 상태(AssistantRunProgress)와 함께 모델 패키지로
package com.ekl.core.assistant;

import java.util.UUID;

/** A department the model may suggest in this run: its key maps to this id and name. */
public record AssistantCandidateDepartment(UUID id, String name) {}
