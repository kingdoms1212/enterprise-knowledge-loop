// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 호출 방향(Service → BLO → DAO)과 Base 구조를 구조 시험으로 고정
package com.ekl.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * 계층 규칙. 트랜잭션은 Service에서만 열고, BLO는 Service를 부르지 않으며, Service는 다른 Service를 부르지 않는다.
 * 여러 객체를 엮는 일은 Service가 자기 BLO와 다른 객체의 BLO를 불러 한다. dao 패키지의 DAO는 BaseDao나
 * AppendOnlyDao를 상속한다(검색·권한 판정·정책 그래프처럼 묶지 않기로 한 것만 예외).
 */
class LayerRulesTest {
    /** DAOs that stay outside the Base structure (design decision 2026-12-30). */
    private static final Set<String> DAO_EXCEPTIONS = Set.of(
            "com.ekl.core.retrieval.dao.DocumentQueryDaoImpl",
            "com.ekl.common.acl.dao.AuthorizationDaoImpl",
            "com.ekl.common.acl.dao.PolicyGraphDaoImpl");

    private static JavaClasses classes;

    @BeforeAll
    static void load() {
        classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.ekl");
    }

    @Test
    void bloNeverCallsAService() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "blo")) continue;
            type.getDirectDependenciesFromSelf().forEach(dependency -> {
                if (isService(dependency.getTargetClass())) {
                    found.add(outer(type) + " -> " + outer(dependency.getTargetClass()));
                }
            });
        }
        check("blo-service", found);
    }

    @Test
    void transactionsAreOpenedOnlyInServices() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "blo") && !inLayer(type, "dao")) continue;
            if (type.isAnnotatedWith("org.springframework.transaction.annotation.Transactional")
                    || type.getMethods().stream().anyMatch(method ->
                    method.isAnnotatedWith("org.springframework.transaction.annotation.Transactional"))) {
                found.add(outer(type) + " @Transactional");
            }
            type.getDirectDependenciesFromSelf().forEach(dependency -> {
                var target = dependency.getTargetClass().getName();
                if (target.startsWith("org.springframework.transaction.support.TransactionTemplate")
                        || target.equals("org.springframework.transaction.PlatformTransactionManager")) {
                    found.add(outer(type) + " -> " + dependency.getTargetClass().getSimpleName());
                }
            });
        }
        check("transaction", found);
    }

    @Test
    void serviceNeverCallsAnotherService() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "service") || !type.getSimpleName().endsWith("ServiceImpl")) continue;
            var own = new ArrayList<String>();
            type.getAllRawInterfaces().forEach(implemented -> own.add(implemented.getName()));
            type.getDirectDependenciesFromSelf().forEach(dependency -> {
                var target = dependency.getTargetClass();
                var owner = outerClass(target);
                if (isService(target) && !own.contains(owner.getName()) && !owner.equals(outerClass(type))) {
                    found.add(outer(type) + " -> " + outer(target));
                }
            });
        }
        check("service-service", found);
    }

    @Test
    void everyDaoExtendsTheBaseStructure() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "dao") || !type.isAnnotatedWith("org.springframework.stereotype.Repository")) continue;
            if (DAO_EXCEPTIONS.contains(type.getName())) continue;
            boolean base = type.getAllRawSuperclasses().stream().anyMatch(parent ->
                    parent.getName().equals("com.ekl.framework.dao.BaseDao")
                            || parent.getName().equals("com.ekl.framework.dao.AppendOnlyDao"));
            if (!base) found.add(type.getName());
        }
        check("dao-base", found);
    }

    /**
     * Short-transaction Services (TransactionTemplate per phase, model calls between phases with no transaction):
     * an @Transactional on the class or a method would make the phases join one outer transaction that holds the
     * database connection during model calls (2026-12-26).
     */
    @Test
    void shortTransactionServicesHaveNoDeclarativeTransaction() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!inLayer(type, "service")) continue;
            boolean template = type.getDirectDependenciesFromSelf().stream().anyMatch(dependency ->
                    dependency.getTargetClass().getName().equals("org.springframework.transaction.support.TransactionTemplate"));
            if (!template) continue;
            if (type.isAnnotatedWith("org.springframework.transaction.annotation.Transactional")
                    || type.getMethods().stream().anyMatch(method ->
                    method.isAnnotatedWith("org.springframework.transaction.annotation.Transactional"))) {
                found.add(outer(type) + " @Transactional with TransactionTemplate");
            }
        }
        check("short-transaction", found);
    }

    /**
     * Known violations still being removed, one per line {@code rule: violation} (known-violations.txt). A new
     * violation fails at once; when the list is empty every rule is strict.
     */
    private static void check(String rule, Set<String> found) {
        var known = KNOWN.stream().filter(line -> line.startsWith(rule + ": "))
                .map(line -> line.substring(rule.length() + 2)).collect(java.util.stream.Collectors.toSet());
        var added = new TreeSet<>(found);
        added.removeAll(known);
        System.out.println("ARCH|" + rule + "|" + found.size() + " known violation(s) left");
        assertThat(added).as(rule + ": new violations").isEmpty();
        var fixed = new TreeSet<>(known);
        fixed.removeAll(found);
        assertThat(fixed).as(rule + ": fixed, remove them from known-violations.txt").isEmpty();
    }

    private static final List<String> KNOWN = known();

    private static List<String> known() {
        try (var in = LayerRulesTest.class.getResourceAsStream("known-violations.txt")) {
            if (in == null) return List.of();
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines()
                    .map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static boolean inLayer(JavaClass type, String layer) {
        return type.getPackageName().startsWith("com.ekl.") && type.getPackageName().endsWith("." + layer);
    }

    /** A Spring service of this code base: an interface or class named *Service in a service package. */
    private static boolean isService(JavaClass type) {
        var name = outerClass(type);
        return !name.getPackageName().startsWith("com.ekl.framework.") && name.getPackageName().endsWith(".service")
                && (name.getSimpleName().endsWith("Service") || name.getSimpleName().endsWith("ServiceImpl"));
    }

    private static JavaClass outerClass(JavaClass type) {
        var current = type;
        while (current.getEnclosingClass().isPresent()) current = current.getEnclosingClass().get();
        return current;
    }

    private static String outer(JavaClass type) {
        var name = outerClass(type).getName();
        return name.substring("com.ekl.".length());
    }
}
