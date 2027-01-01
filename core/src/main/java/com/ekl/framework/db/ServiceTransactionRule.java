// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 Service 인터페이스 경계의 기본 트랜잭션 규칙: get·list·find·count로 시작하면 읽기 전용, 나머지는 쓰기, 모든 예외에 되돌림
package com.ekl.framework.db;

import java.lang.reflect.Method;
import java.util.List;

import com.ekl.framework.service.ServiceBoundary;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.RollbackRuleAttribute;
import org.springframework.transaction.interceptor.RuleBasedTransactionAttribute;
import org.springframework.transaction.interceptor.TransactionAttribute;
import org.springframework.transaction.interceptor.TransactionAttributeSource;

/**
 * The default transaction of a Service method with no {@code @Transactional} of its own. A method that carries one
 * (isolation, a read named otherwise, noRollbackFor) is left to Spring's standard annotation advisor, so the
 * implementation's own mark wins and no method is wrapped twice.
 */
public final class ServiceTransactionRule implements TransactionAttributeSource {
    /** Method names that only read. */
    public static final List<String> READS = List.of("get", "list", "find", "count");
    private final TransactionAttributeSource annotations = new AnnotationTransactionAttributeSource();

    @Override
    public boolean isCandidateClass(Class<?> targetClass) {
        return ServiceBoundary.isService(targetClass);
    }

    @Override
    public TransactionAttribute getTransactionAttribute(Method method, Class<?> targetClass) {
        if (targetClass == null || !ServiceBoundary.isServiceMethod(method, targetClass)) return null;
        if (annotations.getTransactionAttribute(method, targetClass) != null) return null;
        return rule(method.getName());
    }

    /** The default for a method name: read only for get/list/find/count, else a write; every exception rolls back. */
    public static RuleBasedTransactionAttribute rule(String name) {
        var attribute = new RuleBasedTransactionAttribute();
        attribute.setReadOnly(READS.stream().anyMatch(name::startsWith));
        attribute.setRollbackRules(List.of(new RollbackRuleAttribute(Exception.class)));
        return attribute;
    }
}
