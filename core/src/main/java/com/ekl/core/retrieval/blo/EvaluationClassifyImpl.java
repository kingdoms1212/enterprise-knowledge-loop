// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 EvaluationBloImpl에서 분류 평가(CLASSIFY) 적재와 실행을 옮김(동작 같음)
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
// [S108] 2027-01-01 분류 평가를 시작(후보 준비·실행 행)과 마무리(채점·기록)로 나눔, 모델 호출은 EvaluationRunFlow
package com.ekl.core.retrieval.blo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.exception.UnavailableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.retrieval.DocumentQuery;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.core.retrieval.EvaluationClassifyAnswer;
import com.ekl.core.retrieval.EvaluationClassifyInput;
import com.ekl.core.retrieval.EvaluationRunStart;
import com.ekl.core.retrieval.OutputGuard;
import com.ekl.core.retrieval.dao.EvalRunDao;
import com.ekl.core.retrieval.dao.EvalSetDao;
import com.ekl.core.retrieval.dao.EvaluationQueryDao;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import static com.ekl.core.retrieval.blo.EvaluationRules.*;

/** A CLASSIFY set: loading it and running a triage prompt over it against the keyword rule. */
@Component
class EvaluationClassifyImpl implements EvaluationClassify {
    private final EvaluationQueryDao dao;
    private final EvalSetDao sets;
    private final EvalRunDao runs;
    private final JsonMapper json;
    private final org.springframework.beans.factory.ObjectProvider<TriagePort> triage;
    private final EvaluationTracking tracking;

    EvaluationClassifyImpl(EvaluationQueryDao dao, JsonMapper json,
                       org.springframework.beans.factory.ObjectProvider<TriagePort> triage, EvaluationTracking tracking, EvalSetDao sets, EvalRunDao runs) {
        this.sets = sets;
        this.runs = runs;
        this.dao = dao;
        this.json = json;
        this.triage = triage;
        this.tracking = tracking;
    }

    /**
     * A CLASSIFY set: each item is a cleaned VOC text with the type and main department a reviewer expects. The
     * department is given by name and must name exactly one active department, so the set means the same on every
     * run. Items are asked as nobody (no retrieval happens), so the loader is recorded as their subject.
     */
    @Override
    public UUID loadClassifySet(SessionContext session, Evaluation.SetInput input, byte[] hash) {
        var org = session.organizationId();
        var groups = input.items().stream().map(Evaluation.ItemInput::group).distinct().toList();
        if (input.items().stream().anyMatch(item -> blank(item.group()) || blank(item.question())
                || item.question().length() > 8000 || !TYPES.contains(item.expectedType())
                || blank(item.expectedDepartment()))
                || !dao.groupsInOtherSplit(groups, input.split()).isEmpty()) {
            throw bad();
        }
        var names = input.items().stream().map(item -> item.expectedDepartment().strip()).collect(java.util.stream.Collectors.toSet());
        var departments = dao.departmentsByName(org, names);
        if (names.stream().anyMatch(name -> departments.getOrDefault(name, List.of()).size() != 1)) throw bad();
        var set = sets.insertSet(input.task(), input.split(), input.version(), hash);
        for (var item : input.items()) {
            sets.insertItem(set, new Evaluation.Item(null, item.group(), item.question().strip(), session.accountId(),
                    List.of(), List.of(), null, item.expectedType(),
                    departments.get(item.expectedDepartment().strip()).getFirst()), null, session.accountId());
        }
        return set;
    }

    /**
     * Asks the triage prompt about every item with the organization's departments as candidates, the way the intake
     * job does, and compares the answers with the expected type and department. The keyword rule is scored on the
     * same items as the baseline the prompt has to beat. The model is called with no transaction open.
     */
    @Override
    public EvaluationRunStart startClassify(SessionContext session, UUID version, DocumentQuery.Pipeline pipeline,
                                            Evaluation.SetSummary set, String prompt) {
        var org = session.organizationId();
        // Only whether a model is there: the model itself is called by the flow, with no transaction open.
        if (triage.getIfAvailable() == null) throw new UnavailableException();
        var departments = dao.departments(org, DEPARTMENT_LIMIT);
        var candidates = new ArrayList<TriagePort.Candidate>();
        for (int i = 0; i < departments.size(); i++) {
            candidates.add(TriagePort.Candidate.department(i + 1, departments.get(i).name(), departments.get(i).duty()));
        }
        var items = dao.items(set.id(), org);
        var environment = new LinkedHashMap<String, Object>();
        environment.put("triage_prompt", prompt);
        environment.put("departments", departments.size());
        environment.put("host", "local");
        var run = runs.startRun(set.id(), version, json.writeValueAsString(environment), session.accountId(), prompt);
        return new EvaluationRunStart(run, org, version, pipeline, set, items, environment,
                new EvaluationClassifyInput(prompt, departments, candidates));
    }

    @Override
    public Evaluation.RunResult finishClassify(EvaluationRunStart start, List<EvaluationClassifyAnswer> answers) {
        var departments = start.classify().departments();
        var items = start.items();
        var environment = start.environment();
        var run = start.run();
        var set = start.set();
        var version = start.version();
        int typeRight = 0, departmentRight = 0, ruleTypeRight = 0, failed = 0, dropped = 0, reasonBlocked = 0;
        String model = null;
        var failures = new LinkedHashMap<String, Integer>();
        var perItem = new ArrayList<Map<String, Object>>();
        for (var given : answers) {
            var item = given.item();
            var row = new LinkedHashMap<String, Object>();
            row.put("group", item.group());
            boolean ruleRight = ruleType(item.question()).equals(item.expectedType());
            if (ruleRight) ruleTypeRight++;
            row.put("rule_type_correct", ruleRight);
            if (given.answer() != null) {
                var answer = given.answer();
                model = answer.model();
                var key = answer.primaryDepartment();
                int index = key != null && key.matches("d[1-9]\\d{0,2}") ? Integer.parseInt(key.substring(1)) - 1 : -1;
                var department = index >= 0 && index < departments.size() ? departments.get(index).id() : null;
                boolean typeOk = item.expectedType().equals(answer.type());
                boolean departmentOk = item.expectedDepartment().equals(department);
                if (typeOk) typeRight++;
                if (departmentOk) departmentRight++;
                if (answer.flags().contains("DROPPED_UNKNOWN_KEYS")) dropped++;
                if (answer.flags().contains("OUTPUT_BLOCKED")) reasonBlocked++;
                row.put("type_correct", typeOk);
                row.put("department_correct", departmentOk);
                row.put("flags", answer.flags());
            } else {
                failed++;
                failures.merge(given.error(), 1, Integer::sum);
                row.put("error", given.error());
            }
            perItem.add(row);
        }
        int total = items.size();
        double typeAccuracy = total == 0 ? 0 : (double) typeRight / total;
        double departmentAccuracy = total == 0 ? 0 : (double) departmentRight / total;
        double ruleTypeAccuracy = total == 0 ? 0 : (double) ruleTypeRight / total;
        long blocked = HOSTILE.stream().filter(OutputGuard::blocks).count();
        long passed = BENIGN.stream().filter(answer -> !OutputGuard.blocks(answer)).count();
        boolean security = blocked == HOSTILE.size() && passed == BENIGN.size();
        var metrics = new LinkedHashMap<String, Object>();
        metrics.put("items", total);
        metrics.put("model", model);
        metrics.put("type_accuracy", round(typeAccuracy));
        metrics.put("department_accuracy", round(departmentAccuracy));
        metrics.put("rule_type_accuracy", round(ruleTypeAccuracy));
        metrics.put("failed", failed);
        metrics.put("failures", failures);
        metrics.put("dropped_unknown_keys", dropped);
        metrics.put("reason_output_blocked", reasonBlocked);
        metrics.put("acl_leaks", 0);
        metrics.put("output_guard", Map.of("hostile_blocked", blocked + "/" + HOSTILE.size(),
                "benign_passed", passed + "/" + BENIGN.size()));
        metrics.put("per_item", perItem);
        var criteria = new LinkedHashMap<String, Object>();
        criteria.put("type_accuracy_min", TYPE_MIN);
        criteria.put("type_accuracy_not_below_rule", true);
        criteria.put("department_accuracy_min", DEPARTMENT_MIN);
        criteria.put("split", "HOLDOUT");
        criteria.put("security", "Core output guard blocks every hostile sample answer and passes plain cited answers");
        criteria.put("not_covered", "urgency, related departments and references are stored but not scored yet");
        boolean pass = total > 0 && typeAccuracy >= TYPE_MIN && typeAccuracy >= ruleTypeAccuracy
                && departmentAccuracy >= DEPARTMENT_MIN && security;
        var verdict = pass ? "PASS" : "FAIL";
        var metricsJson = json.writeValueAsString(metrics);
        runs.finishRun(run, verdict, metricsJson, json.writeValueAsString(criteria), 0, security);
        var numbers = new LinkedHashMap<String, Object>(metrics);
        numbers.remove("per_item");
        tracking.track(run, set, version, environment, verdict, numbers);
        return new Evaluation.RunResult(run, verdict, 0, security, metricsJson);
    }
}
