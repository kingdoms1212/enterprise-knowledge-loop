// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S108] 2027-01-01 Service 인터페이스 경계에 기본 트랜잭션 규칙(ServiceTransactionRule)을 AOP로, 직접 단 @Transactional은 스프링 표준 처리기가 그대로
package com.ekl.framework.db;

import java.lang.reflect.Method;

import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.RollbackOn;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Transactions at the Service interface boundary. {@code @EnableTransactionManagement} keeps Spring's standard advisor
 * for the methods that carry {@code @Transactional} (their own isolation, a read named otherwise, noRollbackFor); every
 * other Service method gets the default rule from one more advisor, the same TransactionInterceptor with
 * {@link ServiceTransactionRule} as its attribute source. Flows (..flow packages) are outside the boundary and open none.
 */
@Configuration(proxyBeanMethods = false)
@EnableTransactionManagement(rollbackOn = RollbackOn.ALL_EXCEPTIONS)
public class TransactionConfiguration {

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    static Advisor serviceTransactions(BeanFactory beans) {
        var rule = new ServiceTransactionRule();
        var pointcut = new StaticMethodMatcherPointcut() {
            @Override
            public boolean matches(Method method, Class<?> targetClass) {
                return rule.getTransactionAttribute(method, targetClass) != null;
            }
        };
        pointcut.setClassFilter(rule::isCandidateClass);
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionAttributeSource(rule);
        interceptor.setBeanFactory(beans);
        var advisor = new DefaultPointcutAdvisor(pointcut, interceptor);
        // The same place as the standard transaction advisor: inside the service log (LOWEST_PRECEDENCE - 1).
        advisor.setOrder(Ordered.LOWEST_PRECEDENCE);
        return advisor;
    }
}
