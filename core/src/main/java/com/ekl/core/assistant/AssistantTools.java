// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 AssistantBlo 안의 중첩 타입을 같은 BLO 패키지의 top-level 타입으로(BLO 작업 상태라 패키지 안 접근 유지)
// [S108] 2027-01-01 도구는 flow가 만들어 씀(각 도구는 Service 호출 하나, 짧은 트랜잭션), 모델 패키지로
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

/**
 * The tools a run may use, run by the Service as the runner: each reads with the runner's own session and checks
 * permissions in its own short transaction. Null from search or related means a permission changed.
 */
public interface AssistantTools {
    List<com.ekl.core.retrieval.DocumentQuery.Found> search(String question, int limit);

    List<com.ekl.core.retrieval.DocumentQuery.Found> related(UUID resource, String title, int limit);

    java.util.Optional<List<com.ekl.core.issue.IssueWorkspace.Similar>> similar(UUID issueId);

    java.util.Optional<com.ekl.core.issue.IssueWorkspace.Detail> open(UUID issueId);
}
