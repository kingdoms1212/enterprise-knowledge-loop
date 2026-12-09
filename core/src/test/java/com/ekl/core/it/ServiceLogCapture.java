// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
package com.ekl.core.it;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/** Captures service log lines so tests can check that input data never reaches the log. */
final class ServiceLogCapture extends AbstractAppender implements AutoCloseable {
    private final Logger serviceLog = (Logger) LogManager.getLogger("com.ekl.framework.logging.service");
    final List<String> messages = new CopyOnWriteArrayList<>();

    ServiceLogCapture() {
        super("ServiceLogCapture", null, null, true, Property.EMPTY_ARRAY);
        start();
        serviceLog.addAppender(this);
    }

    @Override
    public void append(LogEvent event) {
        messages.add(event.getMessage().getFormattedMessage());
    }

    @Override
    public void close() {
        serviceLog.removeAppender(this);
        stop();
    }
}
