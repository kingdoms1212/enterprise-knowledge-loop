// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S100] 2027-01-01 요청 추적 id: 요청마다 만들어 로그 문맥(request_id)에 넣고 응답 머리글 X-Request-Id로 돌려줌
package com.ekl.framework.logging;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request a trace id: the caller's X-Request-Id when it is a plain token (letters, digits, '-', at most
 * 64), otherwise a new one. It is in the log context as {@code request_id} while the request runs and is sent back
 * in the X-Request-Id header.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Request-Id";
    public static final String KEY = "request_id";
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9-]{1,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var given = request.getHeader(HEADER);
        var id = given != null && TOKEN.matcher(given).matches() ? given : next();
        response.setHeader(HEADER, id);
        ThreadContext.put(KEY, id);
        try {
            chain.doFilter(request, response);
        } finally {
            ThreadContext.remove(KEY);
        }
    }

    /** A new trace id (also for work that starts without a request: schedulers and workers). */
    public static String next() {
        return UUID.randomUUID().toString();
    }
}
