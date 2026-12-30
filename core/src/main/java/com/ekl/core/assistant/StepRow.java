// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AssistantDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.core.assistant;

import com.ekl.framework.session.SessionContext;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** One stored step; results is the JSON array as text. */
public record StepRow(int step, String kind, String tool, String argument, String outcome, String results,
               List<String> flags, int latencyMs) {}
