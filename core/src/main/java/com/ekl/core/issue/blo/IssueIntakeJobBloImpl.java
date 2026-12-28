// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 분류 제안을 로컬 LLM으로: 후보는 Core가 고르고, 모델 대기 중 잠금 없음, 실패하면 규칙 결과로 채우고 수동 확인 표시
package com.ekl.core.issue.blo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.ai.AiCallFailure;
import com.ekl.core.ai.TriagePort;
import com.ekl.core.issue.dao.IssueIntakeJobDao;
import com.ekl.framework.cluster.ClusterBusyException;
import com.ekl.framework.cluster.ClusterPermits;
import com.ekl.framework.cluster.ClusterSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class IssueIntakeJobBloImpl implements IssueIntakeJobBlo {
    static final String RULE_PROMPT = "voc-rule-v1";
    /** A retryable model failure is tried this many times in all before the rule result is used. */
    static final int MODEL_ATTEMPTS = 3;
    static final int DEPARTMENT_LIMIT = 80;
    static final int REFERENCE_LIMIT = 10;
    private static final Logger log = LoggerFactory.getLogger(IssueIntakeJobBloImpl.class);
    private static final Pattern EMAIL = Pattern.compile(
            "(?<![\\p{L}\\p{N}._%+-])[\\p{L}\\p{N}._%+-]{1,64}@[\\p{L}\\p{N}.-]{1,253}\\.[\\p{L}]{2,63}(?![\\p{L}\\p{N}-])");
    private static final Pattern IDENTIFIER = Pattern.compile("(?<!\\d)\\d{6}[- ]?[1-8]\\d{6}(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+82[-. ]?)?(?:0?1[016789]|0[2-6][1-5]?)[-. ]?\\d{3,4}[-. ]?\\d{4}(?!\\d)");
    private static final Pattern UNRECOGNIZED = Pattern.compile(
            "(?i)[@＠]|[\\p{Cf}\\p{Cc}&&[^\\r\\n\\t]]|\\p{Nd}{7,}|"
                    + "(?:이름|성명|주소|계좌|카드번호|password|address|account number)\\s*[:：]");
    private static final Pattern TERM = Pattern.compile("[\\p{L}\\p{N}]{2,20}");

    private final LocalBlobStore blobs;
    private final IssueIntakeJobDao dao;
    private final ObjectProvider<TriagePort> triage;
    private final ClusterPermits permits;
    private final ClusterSettings settings;
    private final JsonMapper json;

    IssueIntakeJobBloImpl(LocalBlobStore blobs, IssueIntakeJobDao dao, ObjectProvider<TriagePort> triage,
                          ClusterPermits permits, ClusterSettings settings, JsonMapper json) {
        this.blobs = blobs;
        this.dao = dao;
        this.triage = triage;
        this.permits = permits;
        this.settings = settings;
        this.json = json;
    }

    @Override
    public Optional<Prepared> prepare() {
        var event = dao.claim().orElse(null);
        if (event == null) return Optional.empty();

        var input = dao.lockInput(event).orElse(null);
        if (input == null) {
            dao.finish(event, "FAILED", "VOICE_INPUT_UNAVAILABLE");
            return Optional.of(new Prepared(null));
        }

        String body;
        try {
            var bytes = blobs.read(input.blob(), 400_000);
            if (!MessageDigest.isEqual(input.hash(), LocalBlobStore.sha256(bytes))) {
                throw new IOException("VOC blob checksum disagrees");
            }
            body = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (IOException | IllegalArgumentException failure) {
            dao.quarantine(event, "FAILED");
            dao.finish(event, "FAILED", "VOICE_BLOB_INVALID");
            return Optional.of(new Prepared(null));
        }

        var cleanTitle = redact(input.title());
        var cleanBody = redact(body);
        if (UNRECOGNIZED.matcher(cleanTitle).find() || UNRECOGNIZED.matcher(cleanBody).find()) {
            dao.quarantine(event, "REVIEW_REQUIRED");
            dao.finish(event, "FAILED", "VOICE_REVIEW_REQUIRED");
            return Optional.of(new Prepared(null));
        }
        dao.cleaned(event, cleanTitle, cleanBody);
        var rule = rule(cleanTitle, cleanBody, input);

        // Only sanitized text ever leaves Core, and only when a triage prompt passed the evaluation gate (R51).
        var prompt = dao.activeTriagePrompt(input.organization()).orElse(null);
        if (prompt == null || triage.getIfAvailable() == null || cleanBody.isBlank()) {
            dao.analysis(event, new IssueIntakeJobDao.Analysis("SUCCEEDED", ruleOutput("RULE", rule, null),
                    RULE_PROMPT, null, null, null));
            dao.analyzed(event, "ANALYZED");
            dao.finish(event, "SUCCEEDED", null);
            return Optional.of(new Prepared(null));
        }
        var departments = dao.departments(input.organization(), DEPARTMENT_LIMIT);
        var references = dao.referenceCandidates(input.organization(), terms(cleanTitle + " " + cleanBody),
                REFERENCE_LIMIT);
        return Optional.of(new Prepared(new Work(event, input, cleanTitle, cleanBody, rule, prompt, departments,
                references)));
    }

    @Override
    public Outcome suggest(Work work) {
        var port = triage.getIfAvailable();
        if (port == null) return new Outcome(null, "AI_DISABLED", false);
        if (work.departments().isEmpty()) return new Outcome(null, "NO_DEPARTMENTS", false);
        // The suggestion runs on the generation model, so it takes one of the generation slots counted across servers.
        ClusterPermits.Permit permit;
        try {
            permit = settings.enabled() ? permits.acquire("generation", settings.generation()) : () -> { };
        } catch (ClusterBusyException busy) {
            return new Outcome(null, "GENERATION_BUSY", true);
        }
        try (permit) {
            var suggestion = port.triage(work.prompt(), work.title(), truncate(work.body(), 8000),
                    departmentCandidates(work.departments()),
                    candidates("r", work.references().stream().map(IssueIntakeJobDao.Reference::title).toList()));
            return new Outcome(suggestion, null, false);
        } catch (AiCallFailure failure) {
            return new Outcome(null, failure.getMessage(), failure.retryable());
        } catch (RuntimeException failure) {
            log.warn("triage call failed issue={} reason={}", work.event().voice(), failure.getMessage());
            return new Outcome(null, "AI_CALL_FAILED", true);
        }
    }

    @Override
    public void complete(Work work, Outcome outcome) {
        var event = work.event();
        // Another server took the job over after the lease ran out: its result counts, not this one.
        if (!dao.lockLease(event)) return;
        if (!dao.lockForSuggestion(event)) {
            dao.finish(event, "SUCCEEDED", "VOICE_STATE_CHANGED");
            return;
        }
        if (outcome.suggestion() != null) {
            var suggestion = outcome.suggestion();
            var departments = work.departments();
            var output = new LinkedHashMap<String, Object>();
            output.put("mode", "MODEL");
            output.put("model", suggestion.model());
            output.put("type_suggested", suggestion.type());
            output.put("urgency_suggested", suggestion.urgency());
            var primary = departmentId(departments, suggestion.primaryDepartment());
            output.put("primary_department_id", primary);
            // Related departments never repeat the main one (R41), and only candidates count.
            output.put("related_department_ids", suggestion.relatedDepartments().stream()
                    .map(key -> departmentId(departments, key)).filter(java.util.Objects::nonNull)
                    .filter(id -> !id.equals(primary)).distinct().limit(5).toList());
            output.put("reason", suggestion.reason());
            output.put("flags", suggestion.flags());
            output.put("manual_check", suggestion.flags().contains("INJECTION_SUSPECTED"));
            output.put("rule", ruleMap(work.rule()));
            var references = new ArrayList<Map<String, Object>>();
            for (var key : suggestion.references()) {
                var index = index(key, "r", work.references().size());
                if (index >= 0) references.add(Map.of("type", "KNOWLEDGE_VERSION",
                        "id", work.references().get(index).id().toString()));
            }
            dao.analysis(event, new IssueIntakeJobDao.Analysis("SUCCEEDED", json.writeValueAsString(output),
                    work.prompt(), suggestion.model(), json.writeValueAsString(references), null));
            dao.analyzed(event, "ANALYZED");
            dao.finish(event, "SUCCEEDED", null);
            return;
        }
        if (outcome.retryable() && event.attempts() < Math.min(MODEL_ATTEMPTS, event.maxAttempts())) {
            dao.retryLater(event, outcome.errorCode());
            return;
        }
        // T79: the failure stays on record, the rule result fills the triage screen and a person checks it.
        dao.analysis(event, new IssueIntakeJobDao.Analysis("FAILED", null, work.prompt(), null, null,
                outcome.errorCode()));
        dao.analysis(event, new IssueIntakeJobDao.Analysis("SUCCEEDED",
                ruleOutput("RULE_FALLBACK", work.rule(), outcome.errorCode()), RULE_PROMPT, null, null, null));
        dao.analyzed(event, "ANALYSIS_FAILED");
        dao.finish(event, "SUCCEEDED", outcome.errorCode());
    }

    private static RuleSuggestion rule(String title, String body, IssueIntakeJobDao.Input input) {
        String text = (title + " " + body).toLowerCase(Locale.ROOT);
        String type = "INQUIRY";
        if (text.contains("불만") || text.contains("complaint")) type = "COMPLAINT";
        else if (text.contains("제안") || text.contains("proposal")) type = "PROPOSAL";
        else if (text.contains("요청") || text.contains("request")) type = "REQUEST";
        String urgency = switch (input.urgency() == null ? "" : input.urgency()) {
            case "HIGH" -> "HIGH";
            case "URGENT" -> "URGENT";
            default -> "NORMAL";
        };
        return new RuleSuggestion(type, urgency, input.department());
    }

    private String ruleOutput(String mode, RuleSuggestion rule, String error) {
        var output = new LinkedHashMap<String, Object>();
        output.put("mode", mode);
        output.putAll(ruleMap(rule));
        if (error != null) {
            output.put("manual_check", true);
            output.put("error_code", error);
        }
        return json.writeValueAsString(output);
    }

    private static Map<String, Object> ruleMap(RuleSuggestion rule) {
        var output = new LinkedHashMap<String, Object>();
        output.put("type_suggested", rule.type());
        output.put("urgency_suggested", rule.urgency());
        output.put("primary_department_id", rule.department() == null ? null : rule.department().toString());
        return output;
    }

    private static String departmentId(List<IssueIntakeJobDao.Department> departments, String key) {
        int index = index(key, "d", departments.size());
        return index < 0 ? null : departments.get(index).id().toString();
    }

    /** d3 → 2. Keys are positions in the candidate list Core sent; anything else is not a candidate. */
    private static int index(String key, String prefix, int size) {
        if (key == null || !key.matches(prefix + "[1-9]\\d{0,2}")) return -1;
        int index = Integer.parseInt(key.substring(1)) - 1;
        return index < size ? index : -1;
    }

    /** d1, d2 … in list order, each with what the department does when the organization wrote it down (S072). */
    private static List<TriagePort.Candidate> departmentCandidates(List<IssueIntakeJobDao.Department> departments) {
        var result = new ArrayList<TriagePort.Candidate>();
        for (int i = 0; i < departments.size(); i++) {
            result.add(TriagePort.Candidate.department(i + 1, departments.get(i).name(), departments.get(i).duty()));
        }
        return result;
    }

    private static List<TriagePort.Candidate> candidates(String prefix, List<String> names) {
        var result = new ArrayList<TriagePort.Candidate>();
        for (int i = 0; i < names.size(); i++) result.add(new TriagePort.Candidate(prefix + (i + 1), truncate(names.get(i), 200)));
        return result;
    }

    static List<String> terms(String text) {
        var terms = new LinkedHashSet<String>();
        var matcher = TERM.matcher(truncate(text, 600));
        while (matcher.find() && terms.size() < 12) terms.add(matcher.group().toLowerCase(Locale.ROOT));
        return List.copyOf(terms);
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }

    private String redact(String text) {
        var clean = EMAIL.matcher(text).replaceAll("[이메일]");
        clean = IDENTIFIER.matcher(clean).replaceAll("[식별번호]");
        return PHONE.matcher(clean).replaceAll("[전화번호]");
    }
}
