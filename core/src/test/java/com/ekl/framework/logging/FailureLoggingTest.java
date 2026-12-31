// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S100] 2027-01-01 예외 기록: 업무 예외 WARN 한 줄(스택 없음), 예상 밖 예외 ERROR와 스택(메시지 없이), 한 예외는 한 번만, 요청 없이 불린 Service도 기록
package com.ekl.framework.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ErrorCode;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.stereotype.Service;

class FailureLoggingTest {
    private Capture capture;

    @BeforeEach
    void open() {
        capture = new Capture();
    }

    @AfterEach
    void close() {
        capture.close();
        ThreadContext.clearMap();
    }

    @Test
    void aBusinessFailureIsOneWarnLineWithItsCodeAndNoStack() {
        var service = proxy(new Sample(null));
        assertThatThrownBy(service::refuse).isInstanceOf(ConflictException.class);
        assertThat(capture.events).hasSize(1);
        var event = capture.events.get(0);
        assertThat(event.level()).isEqualTo(Level.WARN);
        assertThat(event.thrown()).isNull();
        assertThat(event.message()).contains("method=refuse outcome=FAILURE", "error_type=ConflictException",
                "status=409", "code=ASSIGNMENT_CHANGED", "request_id=");
    }

    @Test
    void anUnexpectedFailureIsErrorWithItsStackButNotItsMessage() {
        var service = proxy(new Sample(null));
        assertThatThrownBy(service::crash).hasMessageContaining("canary-data");
        assertThat(capture.events).hasSize(1);
        var event = capture.events.get(0);
        assertThat(event.level()).isEqualTo(Level.ERROR);
        assertThat(event.thrown()).isNotNull();
        assertThat(event.thrown().getMessage()).isEqualTo(IllegalStateException.class.getName());
        assertThat(event.thrown().getStackTrace()).isNotEmpty();
        assertThat(event.message()).doesNotContain("canary-data");
        assertThat(event.thrown().toString()).doesNotContain("canary-data");
    }

    @Test
    void oneFailureThroughTwoServicesIsLoggedOnce() {
        var inner = proxy(new Sample(null));
        var outer = proxy(new Sample(inner));
        assertThatThrownBy(outer::callInner).isInstanceOf(IllegalStateException.class);
        assertThat(capture.events.stream().filter(event -> event.level() == Level.ERROR)).hasSize(1);
        assertThat(capture.events.stream().filter(event -> event.message().contains("outcome=FAILURE"))).hasSize(1);
    }

    /** A scheduler or worker calls a Service with no request: the line is written and has its own trace id. */
    @Test
    void aCallWithoutARequestIsLoggedWithItsOwnTraceId() {
        assertThat(ThreadContext.get(RequestIdFilter.KEY)).isNull();
        proxy(new Sample(null)).work();
        assertThat(capture.events).hasSize(1);
        assertThat(capture.events.get(0).message()).contains("method=work outcome=SUCCESS")
                .doesNotContain("request_id=null");
        assertThat(ThreadContext.get(RequestIdFilter.KEY)).isNull();
    }

    @Test
    void aRequestKeepsItsTraceId() {
        ThreadContext.put(RequestIdFilter.KEY, "req-1");
        proxy(new Sample(null)).work();
        assertThat(capture.events.get(0).message()).contains("request_id=req-1");
        assertThat(ThreadContext.get(RequestIdFilter.KEY)).isEqualTo("req-1");
    }

    private static Sample proxy(Sample target) {
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvisor(new ServiceLoggingConfiguration().serviceInvocationLogging());
        return (Sample) factory.getProxy();
    }

    @Service
    static class Sample {
        private final Sample inner;

        Sample(Sample inner) {
            this.inner = inner;
        }

        Sample() {
            this(null);
        }

        public void work() {
        }

        public void refuse() {
            throw new ConflictException().code(ErrorCode.ASSIGNMENT_CHANGED);
        }

        public void crash() {
            throw new IllegalStateException("canary-data");
        }

        public void callInner() {
            inner.crash();
        }
    }

    record Event(Level level, String message, Throwable thrown) {
    }

    static final class Capture extends AbstractAppender implements AutoCloseable {
        private final Logger log = (Logger) LogManager.getLogger("com.ekl.framework.logging.service");
        private final Level level = log.getLevel();
        final List<Event> events = new CopyOnWriteArrayList<>();

        Capture() {
            super("FailureLoggingCapture", null, null, true, Property.EMPTY_ARRAY);
            start();
            log.setLevel(Level.INFO);
            log.addAppender(this);
        }

        @Override
        public void append(LogEvent event) {
            events.add(new Event(event.getLevel(), event.getMessage().getFormattedMessage(), event.getThrown()));
        }

        @Override
        public void close() {
            log.removeAppender(this);
            log.setLevel(level);
            stop();
        }
    }
}
