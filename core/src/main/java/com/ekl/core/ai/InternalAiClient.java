// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S061] 2026-12-10 GraphRAG 엔티티·관계 추출 호출
// [S071] 2026-12-28 VOC 분류 제안 호출
// [S073] 2026-12-28 지식 초안 원안 호출
// [S076] 2026-12-28 VOC 처리 도우미 한 단계 호출
// [S082] 2026-12-30 문서 성격 제안 호출
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
package com.ekl.core.ai;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import com.ekl.common.document.port.DocumentParsingPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.json.JsonMapper;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Core → AI service client. Every request goes over HTTPS (verified against the configured CA) and carries an
 * HMAC-SHA256 signature over method, path, body hash, timestamp and nonce (LLM security strategy 4.3).
 */
@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class InternalAiClient implements DocumentCategoryPort, DocumentParsingPort, GenerationPort, RetrievalModelPort, GraphExtractionPort, AssistantPort,
        TriagePort, KnowledgeDraftPort {
    public static final Duration DEADLINE = Duration.ofSeconds(20);
    public static final Duration GENERATION_DEADLINE = Duration.ofSeconds(55);
    /** Rerank runs inside a user's question, so it gets a short deadline and the caller falls back on failure. */
    public static final Duration RERANK_DEADLINE = Duration.ofSeconds(8);

    private final RestClient client;
    private final JsonMapper json;
    private final String keyId;
    private final byte[] secret;

    @Autowired
    InternalAiClient(@Value("${ekl.ai.base-url}") String url, @Value("${ekl.ai.signing-key}") String signingKey,
                     @Value("${ekl.ai.ca-file:}") String caFile, JsonMapper json) {
        this(url, signingKey, httpClient(url, caFile), json);
    }

    InternalAiClient(String url, String signingKey, HttpClient http, JsonMapper json) {
        int separator = signingKey.indexOf('=');
        byte[] decoded;
        try {
            decoded = separator > 0 ? Base64.getDecoder().decode(signingKey.substring(separator + 1)) : new byte[0];
        } catch (IllegalArgumentException invalid) {
            decoded = new byte[0];
        }
        if (decoded.length < 32) {
            throw new IllegalArgumentException("EKL_AI_SIGNING_KEY must be key_id=base64 with at least 32 bytes");
        }
        this.keyId = signingKey.substring(0, separator);
        this.secret = decoded;
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(GENERATION_DEADLINE.plusSeconds(5));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.json = json;
    }

    private static HttpClient httpClient(String url, String caFile) {
        if (!"https".equals(URI.create(url).getScheme())) {
            throw new IllegalArgumentException("EKL_AI_BASE_URL must use https");
        }
        if (caFile.isBlank()) {
            throw new IllegalArgumentException("EKL_AI_CA_FILE is required to verify the AI service certificate");
        }
        try (InputStream pem = Files.newInputStream(Path.of(caFile))) {
            var trust = KeyStore.getInstance(KeyStore.getDefaultType());
            trust.load(null, null);
            int index = 0;
            for (var certificate : CertificateFactory.getInstance("X.509").generateCertificates(pem)) {
                trust.setCertificateEntry("ekl-ca-" + index++, certificate);
            }
            var managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            managers.init(trust);
            var tls = SSLContext.getInstance("TLS");
            tls.init(null, managers.getTrustManagers(), null);
            return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).sslContext(tls)
                    .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(3)).build();
        } catch (IOException | GeneralSecurityException failure) {
            throw new IllegalStateException("cannot load EKL_AI_CA_FILE", failure);
        }
    }

    @Override
    public ParsedDocument parse(ParseRequest request) {
        var data = envelope(request.requestId(), request.schemaVersion(), request.deadline(), request.nonce());
        data.put("task_id", request.taskId());
        data.put("artifact_id", request.artifactId());
        data.put("config_version", request.configVersion());
        data.put("mime", request.mime());
        data.put("content_base64", request.content());
        return send("/internal/parse", data, ParsedDocument.class);
    }

    @Override
    public GeneratedAnswer generate(String question, List<String> context, Map<String, String> sourceMap,
                                    int tokenBudget, String promptVersionId) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(GENERATION_DEADLINE), UUID.randomUUID());
        data.put("question", question);
        data.put("context", context);
        data.put("source_map", sourceMap);
        data.put("token_budget", tokenBudget);
        data.put("prompt_version_id", promptVersionId);
        var result = send("/internal/generate", data, GeneratedAnswer.class);
        if (result.citationKeys() == null || result.flags() == null
                || !sourceMap.keySet().containsAll(result.citationKeys())) {
            throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        }
        return result;
    }

    @Override
    public List<float[]> embed(String model, int dimensions, List<String> texts) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(DEADLINE), UUID.randomUUID());
        data.put("model", model);
        data.put("texts", texts);
        var result = send("/internal/embed", data, Embedded.class);
        // A missing or short vector would be stored against the wrong chunk, so the whole batch is rejected.
        if (!model.equals(result.model()) || result.dimensions() != dimensions || result.vectors() == null
                || result.vectors().size() != texts.size()
                || result.vectors().stream().anyMatch(vector -> vector == null || vector.length != dimensions)) {
            throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        }
        return result.vectors();
    }

    @Override
    public List<Double> rerank(String model, String query, List<String> documents) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(RERANK_DEADLINE), UUID.randomUUID());
        data.put("model", model);
        data.put("query", query);
        data.put("documents", documents);
        var result = send("/internal/rerank", data, Reranked.class);
        if (!model.equals(result.model()) || result.scores() == null || result.scores().size() != documents.size()
                || result.scores().stream().anyMatch(score -> score == null || !Double.isFinite(score))) {
            throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        }
        return result.scores();
    }

    @Override
    public Tokens tokenize(List<String> texts) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(RERANK_DEADLINE), UUID.randomUUID());
        data.put("texts", texts);
        var result = send("/internal/tokenize", data, Tokens.class);
        if (result.analyzer() == null || !result.analyzer().startsWith("kiwi-") || result.tokens() == null
                || result.tokens().size() != texts.size() || result.tokens().stream().anyMatch(java.util.Objects::isNull)) {
            throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        }
        return result;
    }

    @Override
    public ExtractedGraph extract(String text) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(GENERATION_DEADLINE), UUID.randomUUID());
        data.put("ontology_version", ONTOLOGY_VERSION);
        data.put("text", text);
        var result = send("/internal/extract-graph", data, Extracted.class);
        // The AI service already validated the graph; indexes are checked again because Core stores by position.
        if (!ONTOLOGY_VERSION.equals(result.ontologyVersion()) || result.entities() == null || result.relations() == null
                || result.relations().stream().anyMatch(relation -> relation.from() < 0 || relation.to() < 0
                        || relation.from() >= result.entities().size() || relation.to() >= result.entities().size())) {
            throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        }
        return new ExtractedGraph(result.mode(), result.entities(), result.relations());
    }

    private static final java.util.Set<String> TYPES = java.util.Set.of("COMPLAINT", "PROPOSAL", "REQUEST", "INQUIRY");
    private static final java.util.Set<String> URGENCIES = java.util.Set.of("NORMAL", "HIGH", "URGENT");

    @Override
    public Suggestion triage(String promptVersionId, String title, String text, List<Candidate> departments,
                             List<Candidate> references) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(GENERATION_DEADLINE), UUID.randomUUID());
        data.put("prompt_version_id", promptVersionId);
        data.put("title", title);
        data.put("text", text);
        data.put("departments", departments);
        data.put("references", references);
        var result = send("/internal/triage", data, Suggestion.class);
        var departmentKeys = departments.stream().map(Candidate::key).collect(java.util.stream.Collectors.toSet());
        var referenceKeys = references.stream().map(Candidate::key).collect(java.util.stream.Collectors.toSet());
        // The AI service already dropped unknown keys; a response that still names one is not used at all.
        if (!promptVersionId.equals(result.promptVersionId()) || !TYPES.contains(result.type())
                || !URGENCIES.contains(result.urgency()) || result.relatedDepartments() == null
                || result.references() == null || result.flags() == null
                || (result.primaryDepartment() != null && !departmentKeys.contains(result.primaryDepartment()))
                || !departmentKeys.containsAll(result.relatedDepartments())
                || !referenceKeys.containsAll(result.references())) {
            throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        }
        return result;
    }

    // [S082] 2026-12-30 문서 성격 제안
    @Override
    public DocumentCategoryPort.CategorySuggestion suggest(String promptVersionId, String title, String text) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(GENERATION_DEADLINE), UUID.randomUUID());
        data.put("prompt_version_id", promptVersionId);
        data.put("title", title);
        data.put("text", text);
        var result = send("/internal/document-category", data, DocumentCategoryPort.CategorySuggestion.class);
        if (!promptVersionId.equals(result.promptVersionId()) || !CATEGORIES.contains(result.category())
                || !("DUMMY".equals(result.mode()) || "MODEL".equals(result.mode())) || result.flags() == null
                || !FLAGS.containsAll(result.flags()) || (result.reason() != null && result.reason().length() > 200)) {
            throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        }
        return result;
    }

    // [S073] 2026-12-28 지식 초안 원안
    @Override
    public Draft draft(String promptVersionId, KnowledgeDraftPort.Material material) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(GENERATION_DEADLINE), UUID.randomUUID());
        data.put("prompt_version_id", promptVersionId);
        data.put("title", material.title());
        data.put("voc_title", material.vocTitle());
        data.put("voc", material.voc());
        data.put("decision", material.decision());
        data.put("reason", material.reason());
        data.put("outcome", material.outcome());
        data.put("applicability", material.applicability());
        data.put("limitations", material.limitations());
        var result = send("/internal/knowledge-draft", data, Draft.class);
        var sections = result.sections();
        if (!promptVersionId.equals(result.promptVersionId()) || result.title() == null || result.title().isBlank()
                || result.title().length() > 255 || sections == null || sections.solution() == null
                || sections.solution().isBlank() || result.flags() == null
                || java.util.stream.Stream.of(sections.problem(), sections.solution(), sections.conditions(),
                        sections.limitations()).anyMatch(part -> part == null || part.length() > 4000)) {
            throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        }
        return result;
    }

    // [S076] 2026-12-28 VOC 처리 도우미 한 단계. AI 서비스가 이미 거른 답을 여기서 한 번 더 본다
    private static final java.util.Set<String> TOOLS = java.util.Set.of("search", "similar_issues", "open_issue",
            "follow_relation");

    @Override
    public Step step(String promptVersionId, AssistantPort.Material material) {
        var data = envelope(UUID.randomUUID(), "1", Instant.now().plus(GENERATION_DEADLINE), UUID.randomUUID());
        data.put("prompt_version_id", promptVersionId);
        data.put("voc_title", material.vocTitle());
        data.put("voc", material.voc());
        data.put("tools", material.tools());
        data.put("kinds", material.kinds());
        data.put("departments", material.departments());
        data.put("history", material.history());
        data.put("remaining_steps", material.remainingSteps());
        var result = send("/internal/agent-step", data, Step.class);
        var keys = material.history().stream().flatMap(done -> done.results().stream()).map(AssistantPort.Result::key)
                .collect(java.util.stream.Collectors.toSet());
        var departments = material.departments().stream().map(TriagePort.Candidate::key)
                .collect(java.util.stream.Collectors.toSet());
        boolean valid = promptVersionId.equals(result.promptVersionId()) && result.flags() != null;
        if (valid && "TOOL".equals(result.action())) {
            valid = TOOLS.contains(result.tool()) && material.tools().contains(result.tool()) && result.proposal() == null
                    && (result.argument() == null || result.argument().length() <= 200);
        } else if (valid && "FINAL".equals(result.action())) {
            var proposal = result.proposal();
            valid = result.tool() == null && proposal != null && proposal.evidence() != null
                    && keys.containsAll(proposal.evidence())
                    && (proposal.kind() == null || material.kinds().contains(proposal.kind()))
                    && (!"TRIAGE".equals(proposal.kind()) || (TYPES.contains(proposal.type())
                        && URGENCIES.contains(proposal.urgency()) && departments.contains(proposal.department())));
        } else {
            valid = false;
        }
        if (!valid) throw new AiCallFailure("AI_INVALID_RESPONSE", false);
        return result;
    }

    record Extracted(@com.fasterxml.jackson.annotation.JsonProperty("ontology_version") String ontologyVersion,
                     String mode, List<Entity> entities, List<Relation> relations) {
    }

    record Embedded(String model, int dimensions, List<float[]> vectors) {
    }

    record Reranked(String model, List<Double> scores) {
    }

    private Map<String, Object> envelope(UUID id, String version, Instant deadline, UUID nonce) {
        var data = new LinkedHashMap<String, Object>();
        data.put("request_id", id);
        data.put("schema_version", version);
        data.put("deadline", deadline.toString());
        data.put("nonce", nonce);
        return data;
    }

    private <T> T send(String path, Map<String, Object> payload, Class<T> type) {
        try {
            byte[] body = json.writeValueAsBytes(payload);
            var timestamp = Long.toString(Instant.now().getEpochSecond());
            var nonce = UUID.randomUUID().toString();
            var response = client.post().uri(path).contentType(MediaType.APPLICATION_JSON)
                    .header("x-ekl-key-id", keyId).header("x-ekl-timestamp", timestamp)
                    .header("x-ekl-nonce", nonce).header("x-ekl-signature", sign(path, body, timestamp, nonce))
                    .body(body).retrieve().body(type);
            if (response == null) {
                throw new AiCallFailure("AI_INVALID_RESPONSE", false);
            }
            return response;
        } catch (RestClientResponseException failure) {
            int status = failure.getStatusCode().value();
            if (status == 504) {
                throw new AiCallFailure("AI_TIMEOUT", true);
            }
            boolean retryable = status == 408 || status == 429 || status >= 500;
            throw new AiCallFailure(retryable ? "AI_UNAVAILABLE" : "AI_REQUEST_REJECTED", retryable);
        } catch (RestClientException failure) {
            boolean timeout = NestedExceptionUtils.getMostSpecificCause(failure) instanceof HttpTimeoutException;
            throw new AiCallFailure(timeout ? "AI_TIMEOUT" : "AI_UNAVAILABLE", true);
        }
    }

    /** base64(HMAC-SHA256(secret, METHOD \n PATH \n sha256_hex(body) \n timestamp \n nonce)). */
    String sign(String path, byte[] body, String timestamp, String nonce) {
        try {
            var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            var canonical = String.join("\n", "POST", path, digest, timestamp, nonce);
            return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(UTF_8)));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
