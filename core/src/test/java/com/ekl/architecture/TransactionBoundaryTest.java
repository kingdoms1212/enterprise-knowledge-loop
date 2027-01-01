// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 Service 인터페이스 경계 트랜잭션 규칙과 flow 패키지 규칙을 구조 시험으로 고정
package com.ekl.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;

import com.ekl.framework.db.ServiceTransactionRule;
import com.ekl.framework.service.ServiceBoundary;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 트랜잭션 경계. Service 인터페이스 메서드는 기본 규칙(get·list·find·count로 시작하면 읽기 전용, 나머지는 쓰기, 모든
 * 예외에 되돌림)을 AOP로 받고, 규칙과 다른 것(격리 수준, 이름과 다른 읽기, noRollbackFor)만 구현 메서드에
 * {@code @Transactional}로 적는다. 트랜잭션이 걸리면 안 되는 일(모델 호출을 기다리는 흐름)은 flow 패키지에 두고,
 * flow는 Service와 모델 포트만 부른다.
 */
class TransactionBoundaryTest {
    /** Packages a flow must not reach: the database is reached only through a Service. */
    private static final Set<String> FORBIDDEN_IN_FLOW = Set.of(
            "org.springframework.transaction.support.TransactionTemplate",
            "org.springframework.transaction.PlatformTransactionManager",
            "org.springframework.transaction.interceptor.TransactionAspectSupport",
            "org.springframework.jdbc.core.simple.JdbcClient",
            "org.springframework.jdbc.core.JdbcTemplate",
            "javax.sql.DataSource");

    private static JavaClasses classes;

    @BeforeAll
    static void load() {
        classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.ekl");
    }

    /** An implementation mark equal to the boundary rule is noise that hides the ones that differ. */
    @Test
    void serviceMethodsMarkOnlyWhatDiffersFromTheRule() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "service") || type.isInterface()) continue;
            var real = type.reflect();
            if (AnnotatedElementUtils.hasAnnotation(real, Transactional.class)) {
                found.add(type.getSimpleName() + " class-level @Transactional (mark the methods that differ)");
            }
            for (Method method : real.getDeclaredMethods()) {
                var mark = method.getAnnotation(Transactional.class);
                if (mark != null && sameAsRule(mark, method.getName())) {
                    found.add(type.getSimpleName() + "." + method.getName() + " repeats the default rule");
                }
            }
        }
        assertThat(found).isEmpty();
    }

    /** Only Services carry @Transactional; a flow, BLO, DAO or controller carries none. */
    @Test
    void onlyServicesCarryTransactional() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (inLayer(type, "service") || type.getPackageName().startsWith("com.ekl.framework.")) continue;
            if (type.isAnnotatedWith(Transactional.class) || type.getMethods().stream()
                    .anyMatch(method -> method.isAnnotatedWith(Transactional.class))) {
                found.add(type.getName());
            }
        }
        assertThat(found).isEmpty();
    }

    /** flow → Service, model ports and framework pieces only: no BLO, no DAO, no transaction, no connection. */
    @Test
    void flowsReachTheDatabaseOnlyThroughServices() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "flow")) continue;
            type.getDirectDependenciesFromSelf().forEach(dependency -> {
                var target = dependency.getTargetClass();
                if (inLayer(target, "blo") || inLayer(target, "dao") || FORBIDDEN_IN_FLOW.contains(target.getName())) {
                    found.add(type.getSimpleName() + " -> " + target.getName());
                }
            });
        }
        assertThat(found).isEmpty();
    }

    /** A Service, BLO or DAO never calls a flow: the flow is the one that orders them. */
    @Test
    void nothingBelowAFlowCallsIt() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "service") && !inLayer(type, "blo") && !inLayer(type, "dao")) continue;
            type.getDirectDependenciesFromSelf().forEach(dependency -> {
                if (inLayer(dependency.getTargetClass(), "flow")) {
                    found.add(type.getSimpleName() + " -> " + dependency.getTargetClass().getName());
                }
            });
        }
        assertThat(found).isEmpty();
    }

    /** Every *FlowImpl implements its *Flow interface, so the log boundary finds it (helpers such as QueryModels are not flows). */
    @Test
    void everyFlowIsBehindAnInterface() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "flow") || type.isInterface() || !type.getSimpleName().endsWith("FlowImpl")) continue;
            if (!ServiceBoundary.isFlow(type.reflect())) found.add(type.getName());
        }
        assertThat(found).isEmpty();
    }

    /** The rule itself: reads by name are read only, everything else writes, a checked exception rolls back too. */
    @Test
    void theDefaultRuleReadsByNameAndRollsBackOnEveryException() throws Exception {
        assertThat(ServiceTransactionRule.rule("getDocument").isReadOnly()).isTrue();
        assertThat(ServiceTransactionRule.rule("listIssues").isReadOnly()).isTrue();
        assertThat(ServiceTransactionRule.rule("findSubject").isReadOnly()).isTrue();
        assertThat(ServiceTransactionRule.rule("countLeaks").isReadOnly()).isTrue();
        assertThat(ServiceTransactionRule.rule("create").isReadOnly()).isFalse();
        assertThat(ServiceTransactionRule.rule("create").rollbackOn(new java.io.IOException())).isTrue();
        assertThat(ServiceTransactionRule.rule("create").rollbackOn(new IllegalStateException())).isTrue();

        var rule = new ServiceTransactionRule();
        var service = Class.forName("com.ekl.core.issue.service.IssueServiceImpl");
        var flow = Class.forName("com.ekl.core.issue.flow.IssueIntakeJobFlowImpl");
        // get comes from the BaseService template and carries no mark: the rule gives it a read-only transaction.
        assertThat(rule.getTransactionAttribute(service.getMethod("get",
                com.ekl.framework.session.RequestActor.class, java.util.UUID.class), service).isReadOnly()).isTrue();
        // find keeps its own REPEATABLE_READ mark, so the rule leaves it to Spring's annotation advisor.
        assertThat(rule.getTransactionAttribute(service.getMethod("find",
                com.ekl.framework.session.RequestActor.class, java.util.UUID.class), service)).isNull();
        assertThat(rule.getTransactionAttribute(flow.getMethod("processNext"), flow)).isNull();
    }

    private static boolean sameAsRule(Transactional mark, String name) {
        boolean read = ServiceTransactionRule.READS.stream().anyMatch(name::startsWith);
        return mark.readOnly() == read && mark.isolation() == Isolation.DEFAULT
                && mark.propagation() == Propagation.REQUIRED && mark.timeout() == -1 && mark.timeoutString().isEmpty()
                && mark.value().isEmpty() && mark.transactionManager().isEmpty() && mark.label().length == 0
                && mark.rollbackFor().length == 0 && mark.rollbackForClassName().length == 0
                && mark.noRollbackFor().length == 0 && mark.noRollbackForClassName().length == 0;
    }

    private static boolean inLayer(JavaClass type, String layer) {
        return type.getPackageName().startsWith("com.ekl.") && type.getPackageName().endsWith("." + layer);
    }
}
