// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S100] 2027-01-01 예외 기록의 주 위치: 업무 예외는 WARN 한 줄(코드만, 스택 없음), 예상 밖 예외는 ERROR와 스택 한 번, 줄마다 request_id
package com.ekl.framework.logging;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.TimeUnit;

import com.ekl.framework.exception.BusinessException;
import org.aopalliance.intercept.MethodInterceptor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Service;

@Configuration(proxyBeanMethods = false)
class ServiceLoggingConfiguration {
    private static final Logger LOG = LogManager.getLogger("com.ekl.framework.logging.service");

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    Advisor serviceInvocationLogging() {
        var pointcut = new StaticMethodMatcherPointcut() {
            @Override
            public boolean matches(Method method, Class<?> targetClass) {
                return Modifier.isPublic(method.getModifiers()) && method.getDeclaringClass() != Object.class;
            }
        };
        pointcut.setClassFilter(type -> type.getPackageName().startsWith("com.ekl.")
                && AnnotatedElementUtils.hasAnnotation(type, Service.class));

        MethodInterceptor interceptor = invocation -> {
            var service = invocation.getThis().getClass().getSimpleName();
            var method = invocation.getMethod().getName();
            var started = System.nanoTime();
            // A call that starts without a request (scheduler, worker) gets its own trace id for its log lines.
            boolean own = ThreadContext.get(RequestIdFilter.KEY) == null;
            if (own) ThreadContext.put(RequestIdFilter.KEY, RequestIdFilter.next());
            try {
                var result = invocation.proceed();
                LOG.info("service={} method={} outcome=SUCCESS duration_ms={} request_id={}", service, method,
                        elapsed(started), ThreadContext.get(RequestIdFilter.KEY));
                return result;
            } catch (BusinessException failure) {
                if (FailureLog.first(failure)) {
                    LOG.warn("service={} method={} outcome=FAILURE duration_ms={} error_type={} status={} code={}"
                                    + " request_id={}", service, method, elapsed(started),
                            failure.getClass().getSimpleName(), failure.status(), failure.properties().get("code"),
                            ThreadContext.get(RequestIdFilter.KEY));
                }
                throw failure;
            } catch (Throwable failure) {
                if (FailureLog.first(failure)) {
                    LOG.error("service={} method={} outcome=FAILURE duration_ms={} error_type={} request_id={}",
                            service, method, elapsed(started), failure.getClass().getSimpleName(),
                            ThreadContext.get(RequestIdFilter.KEY), FailureLog.stackOnly(failure));
                }
                throw failure;
            } finally {
                if (own) ThreadContext.remove(RequestIdFilter.KEY);
            }
        };
        var advisor = new DefaultPointcutAdvisor(pointcut, interceptor);
        advisor.setOrder(Ordered.LOWEST_PRECEDENCE - 1);
        return advisor;
    }

    private static long elapsed(long started) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }
}
