// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AssistantBlo 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.core.assistant;

import com.ekl.core.ai.AssistantPort;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.assistant.Assistant;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A tool that ran: the step to record, and a reason to stop the run (null to go on). */
public record AssistantUsed(AssistantPort.Done done, List<Assistant.Result> results, String stop, int latencyMs) {}
