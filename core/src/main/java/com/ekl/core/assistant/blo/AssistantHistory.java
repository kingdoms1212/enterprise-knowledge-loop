// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 AssistantBloImpl에서 실행 기록 보기을 옮김(동작 같음)
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.assistant.blo;

import java.util.Map;
import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.assistant.Assistant;

interface AssistantHistory {
    Assistant.Runs runs(SessionContext session, UUID issueId, boolean enabled);

    Map<String, Object> map(String stored);
}
