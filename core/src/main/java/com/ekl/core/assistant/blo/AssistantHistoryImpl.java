// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 AssistantBloImpl에서 실행 기록 보기을 옮김(동작 같음)
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
// [S108] 2027-01-01 flow 분리·Service 경계 트랜잭션에 맞춤
package com.ekl.core.assistant.blo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.assistant.Assistant;
import com.ekl.core.assistant.dao.AssistantDao;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import static com.ekl.core.assistant.AssistantText.*;

/** This person's runs on an issue, as stored, with every title checked against what they can read now. */
@Component
class AssistantHistoryImpl implements AssistantHistory {
    private final AuthorizationBlo authorization;
    private final AssistantDao dao;
    private final JsonMapper json;

    AssistantHistoryImpl(AuthorizationBlo authorization, AssistantDao dao, JsonMapper json) {
        this.authorization = authorization;
        this.dao = dao;
        this.json = json;
    }

    @Override
    public Assistant.Runs runs(SessionContext session, UUID issueId, boolean enabled) {
        var runs = new ArrayList<Assistant.Run>();
        var readable = new LinkedHashMap<UUID, Boolean>();
        for (var row : dao.runs(issueId, session.accountId(), RUNS_SHOWN)) {
            var steps = dao.steps(row.id()).stream().map(step -> new Assistant.Step(step.step(), step.kind(), step.tool(),
                    step.argument(), step.outcome(), visible(session, readable, results(step.results())), step.flags(),
                    step.latencyMs())).toList();
            var proposal = dao.proposalOfRun(row.id()).map(p -> {
                var all = new LinkedHashMap<String, Assistant.Result>();
                steps.forEach(step -> step.results().forEach(result -> all.put(result.key(), result)));
                var evidence = strings(p.evidence()).stream().map(all::get).filter(Objects::nonNull).toList();
                return new Assistant.Proposal(p.id(), p.kind(), map(p.before()), map(p.after()), p.reason(), evidence,
                        p.state(), p.decisionNote());
            }).orElse(null);
            runs.add(new Assistant.Run(row.id(), row.state(), row.stopReason(), row.steps(), row.model(),
                    row.promptVersion(), row.startedAt(), row.finishedAt(), steps, proposal));
        }
        return new Assistant.Runs(enabled, runs);
    }

    /** Titles the reader cannot open now are hidden; the key and kind stay so the record still reads in order. */
    private List<Assistant.Result> visible(com.ekl.framework.session.SessionContext session, Map<UUID, Boolean> cache,
                                           List<Assistant.Result> results) {
        return results.stream().map(result -> {
            boolean allowed = cache.computeIfAbsent(result.id(), id -> {
                var access = authorization.checkRead(session, id, result.kind());
                return access.allowed() && !access.emergency();
            });
            return allowed ? result : new Assistant.Result(result.key(), result.kind(), null, null);
        }).toList();
    }

    private List<Assistant.Result> results(String stored) {
        return json.readValue(stored, new TypeReference<List<Assistant.Result>>() {});
    }

    @Override
    public Map<String, Object> map(String stored) {
        return json.readValue(stored, new TypeReference<LinkedHashMap<String, Object>>() {});
    }

    private List<String> strings(String stored) {
        return json.readValue(stored, new TypeReference<List<String>>() {});
    }
}
