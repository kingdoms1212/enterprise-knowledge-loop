// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
package com.ekl.core.ai;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalAiClientTest {
    private static final byte[] SECRET = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);
    private static final String KEY = "core-test=" + Base64.getEncoder().encodeToString(SECRET);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void signsTheGenerationContractAndReadsModelFlags() throws Exception {
        var request = new AtomicReference<JsonNode>();
        var body = new AtomicReference<byte[]>();
        var headers = new AtomicReference<Headers>();
        var server = server(200, """
                {"answer":"휴가는 15일이다 [s1].","citation_keys":["s1"],
                 "usage":{"input_tokens":120,"output_tokens":12},"mode":"MODEL","flags":["OUTPUT_BLOCKED"]}
                """, request, body, headers);
        try {
            var answer = client(server).generate("휴가 규정은?", List.of("Sample context"),
                    Map.of("s1", "Sample reference"), 16, "content-search-v1");
            var sent = headers.get();
            var timestamp = sent.getFirst("x-ekl-timestamp");
            var nonce = sent.getFirst("x-ekl-nonce");
            assertThat(sent.getFirst("Authorization")).isNull();
            assertThat(sent.getFirst("x-ekl-key-id")).isEqualTo("core-test");
            assertThat(Math.abs(Instant.now().getEpochSecond() - Long.parseLong(timestamp))).isLessThan(5);
            assertThat(sent.getFirst("x-ekl-signature"))
                    .isEqualTo(expectedSignature("/internal/generate", body.get(), timestamp, nonce));
            assertThat(request.get().get("question").asString()).isEqualTo("휴가 규정은?");
            assertThat(request.get().get("schema_version").asString()).isEqualTo("1");
            assertThat(request.get().get("context").get(0).asString()).isEqualTo("Sample context");
            assertThat(request.get().get("source_map").get("s1").asString()).isEqualTo("Sample reference");
            assertThat(answer.mode()).isEqualTo("MODEL");
            assertThat(answer.citationKeys()).containsExactly("s1");
            assertThat(answer.flags()).containsExactly("OUTPUT_BLOCKED");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void modelTimeoutIsReportedSeparately() throws Exception {
        var server = server(504, "{\"detail\":\"TIMEOUT\"}", new AtomicReference<>(), new AtomicReference<>(),
                new AtomicReference<>());
        try {
            assertThatThrownBy(() -> client(server).generate("q", List.of("c"), Map.of("s1", "v"), 16, "p"))
                    .isInstanceOf(AiCallFailure.class).hasMessage("AI_TIMEOUT");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void refusesPlainHttpWeakKeysAndMissingCa() {
        assertThatThrownBy(() -> new InternalAiClient("http://127.0.0.1:8001", KEY, "ca.crt", JSON))
                .hasMessageContaining("https");
        assertThatThrownBy(() -> new InternalAiClient("https://127.0.0.1:8001", KEY, "", JSON))
                .hasMessageContaining("EKL_AI_CA_FILE");
        assertThatThrownBy(() -> new InternalAiClient("https://127.0.0.1:8001", "short=YWJj", HttpClient.newHttpClient(),
                JSON)).hasMessageContaining("32 bytes");
    }

    private static InternalAiClient client(HttpServer server) {
        return new InternalAiClient("http://127.0.0.1:" + server.getAddress().getPort(), KEY,
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build(), JSON);
    }

    private static HttpServer server(int status, String reply, AtomicReference<JsonNode> request,
                                     AtomicReference<byte[]> body, AtomicReference<Headers> headers) throws IOException {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/generate", exchange -> {
            try (exchange) {
                headers.set(exchange.getRequestHeaders());
                body.set(exchange.getRequestBody().readAllBytes());
                request.set(JSON.readTree(body.get()));
                byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        return server;
    }

    private static String expectedSignature(String path, byte[] body, String timestamp, String nonce) throws Exception {
        var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET, "HmacSHA256"));
        return Base64.getEncoder().encodeToString(mac.doFinal(
                String.join("\n", "POST", path, digest, timestamp, nonce).getBytes(StandardCharsets.UTF_8)));
    }
}
