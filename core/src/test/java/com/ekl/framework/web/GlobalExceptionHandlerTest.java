// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S099] 2027-01-01 업무 예외의 HTTP 응답이 예전 ResponseStatusException 응답과 같은지(상태·머리글·JSON) 비교
package com.ekl.framework.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.function.Supplier;

import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnavailableException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.ratelimit.RateLimitedException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Before the change the business code threw ResponseStatusException and the problem-details handler answered it.
 * Now it throws a business exception and GlobalExceptionHandler answers. The same request must get the same status,
 * headers and JSON (the {@code instance} path aside, which is the request path in both when it is set).
 */
class GlobalExceptionHandlerTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** As Spring Boot registers it when spring.mvc.problemdetails.enabled is true (application.yml). */
    @ControllerAdvice
    static class ProblemDetails extends ResponseEntityExceptionHandler {
    }

    private final ResponseEntityExceptionHandler problems = new ProblemDetails();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Failing())
            .setControllerAdvice(new GlobalExceptionHandler(problems), problems).build();

    @Test
    void everyKindOfFailureAnswersAsBefore() throws Exception {
        for (var name : new String[]{"not-found", "reason", "code", "busy", "property", "rate"}) {
            var before = mvc.perform(get("/old/" + name)).andReturn();
            var after = mvc.perform(get("/new/" + name)).andReturn();
            assertThat(after.getResponse().getStatus()).as(name).isEqualTo(before.getResponse().getStatus());
            assertThat(after.getResponse().getContentType()).as(name).isEqualTo(before.getResponse().getContentType());
            assertThat(after.getResponse().getHeader(HttpHeaders.RETRY_AFTER)).as(name)
                    .isEqualTo(before.getResponse().getHeader(HttpHeaders.RETRY_AFTER));
            assertThat(body(after, "/new/")).as(name).isEqualTo(body(before, "/old/"));
        }
    }

    @Test
    void theAnswerKeepsStatusDetailAndCode() throws Exception {
        var answer = mvc.perform(get("/new/code")).andReturn();
        var json = JSON.readTree(answer.getResponse().getContentAsString());
        assertThat(answer.getResponse().getStatus()).isEqualTo(409);
        assertThat(json.get("code").asString()).isEqualTo("ASSIGNMENT_CHANGED");
        var reason = JSON.readTree(mvc.perform(get("/new/reason")).andReturn().getResponse().getContentAsString());
        assertThat(reason.get("status").asInt()).isEqualTo(422);
        assertThat(reason.get("detail").asString()).isEqualTo("REASON_REQUIRED");
        var rate = mvc.perform(get("/new/rate")).andReturn().getResponse();
        assertThat(rate.getStatus()).isEqualTo(429);
        assertThat(rate.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("7");
    }

    private static String body(MvcResult result, String prefix) throws Exception {
        var json = (ObjectNode) JSON.readTree(result.getResponse().getContentAsString());
        var instance = json.remove("instance");
        if (instance != null) assertThat(instance.asString()).startsWith(prefix);
        return json.toString();
    }

    @RestController
    static class Failing {
        @GetMapping("/old/{name}")
        String old(@PathVariable String name) {
            throw switch (name) {
                case "not-found" -> new ResponseStatusException(HttpStatus.NOT_FOUND);
                case "reason" -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "REASON_REQUIRED");
                case "code" -> withProperty(new ResponseStatusException(HttpStatus.CONFLICT), "code", "ASSIGNMENT_CHANGED");
                case "busy" -> withProperty(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE), "code",
                        "ORGANIZATION_BUSY");
                case "property" -> withProperty(withProperty(new ResponseStatusException(HttpStatus.FORBIDDEN), "code",
                        "AGREEMENT_READER_REQUIRED"), "department_id", "d-1");
                case "rate" -> oldRateLimit();
                default -> new IllegalArgumentException(name);
            };
        }

        @GetMapping("/new/{name}")
        String now(@PathVariable String name) {
            Supplier<RuntimeException> failure = switch (name) {
                case "not-found" -> NotFoundException::new;
                case "reason" -> () -> new UnprocessableException("REASON_REQUIRED");
                case "code" -> () -> new ConflictException().code(ErrorCode.ASSIGNMENT_CHANGED);
                case "busy" -> () -> new UnavailableException().code(ErrorCode.ORGANIZATION_BUSY);
                case "property" -> () -> new ForbiddenException().code(ErrorCode.AGREEMENT_READER_REQUIRED)
                        .with("department_id", "d-1");
                case "rate" -> () -> new RateLimitedException(ErrorCode.QUERY_RATE_LIMITED, 7);
                default -> () -> new IllegalArgumentException(name);
            };
            throw failure.get();
        }

        private static ResponseStatusException withProperty(ResponseStatusException failure, String name, Object value) {
            failure.getBody().setProperty(name, value);
            return failure;
        }

        /** RateLimitedException as it was before (a ResponseStatusException with Retry-After). */
        private static ResponseStatusException oldRateLimit() {
            var failure = new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS) {
                @Override
                public HttpHeaders getHeaders() {
                    var headers = new HttpHeaders();
                    headers.set(HttpHeaders.RETRY_AFTER, "7");
                    return headers;
                }
            };
            failure.getBody().setProperty("code", "QUERY_RATE_LIMITED");
            failure.getBody().setProperty("retry_after_seconds", 7L);
            return failure;
        }
    }
}
