// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 호출 방향(Service → BLO → DAO)과 Base 구조를 구조 시험으로 고정
// [S092] 2026-12-30 다른 객체의 Service·BLO·DAO 인터페이스 안 타입 참조 금지(오가는 데이터는 모델 패키지 top-level record로)
// [S099] 2027-01-01 업무층(service·blo·dao)은 HTTP 타입(ResponseStatusException·HttpStatus)을 쓰지 않고 업무 예외를 던짐
// [S101] 2027-01-01 업무층(service·blo) 클래스는 상속 없이 인터페이스 구현과 조합으로(Base 상속은 DAO 같은 기술 공통층만)
// [S102] 2027-01-01 업무 패키지(common·core 아래 영역) 사이 순환 금지
// [S091] 2026-12-30 표 소유: DAO 종류(BaseDao·AppendOnlyDao·QueryDao), 행 레코드(T)는 도메인 패키지의 top-level 하나, T를 실제로 씀
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
// [S107] 2027-01-01 상속은 framework Base 템플릿(BaseServiceImpl·BaseCrudServiceImpl·BaseBloImpl·BaseCrudBloImpl)만 허용, 업무 클래스끼리는 금지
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
 * 여러 객체를 엮는 일은 Service가 자기 BLO와 다른 객체의 BLO를 불러 한다. dao 패키지의 DAO는 BaseDao·
 * AppendOnlyDao(표 하나의 소유 DAO)나 QueryDao(여러 표를 읽기만)를 상속한다(검색·권한 판정·정책 그래프처럼 묶지
 * 않기로 한 것만 예외). 소유 DAO의 행 레코드 T는 DAO 안이 아니라 도메인 패키지의 top-level 레코드이고, DAO마다
 * 다르며, 그 DAO(또는 그 DAO를 부르는 쪽)가 Base의 기본 메서드로 실제로 쓴다(형식만 맞춘 상속 금지).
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
                            || parent.getName().equals("com.ekl.framework.dao.AppendOnlyDao")
                            || parent.getName().equals("com.ekl.framework.dao.QueryDao"));
            if (!base) found.add(type.getName());
        }
        check("dao-base", found);
    }

    /** Owner DAOs: the row record is a top-level record of the domain package, and no two DAOs share it. */
    @Test
    void ownerRowTypeIsATopLevelDomainRecordOfItsOwn() {
        var found = new TreeSet<String>();
        var owners = new java.util.TreeMap<String, List<String>>();
        for (var type : ownerDaos()) {
            var row = rowType(type);
            if (row == null) {
                found.add(type.getName() + " has no row type");
                continue;
            }
            if (row.getEnclosingClass().isPresent()) found.add(type.getName() + " declares its row type inside");
            if (row.getPackageName().endsWith(".dao")) found.add(type.getName() + " keeps its row type in a dao package");
            if (!row.isRecord()) found.add(type.getName() + " row type is not a record");
            owners.computeIfAbsent(row.getName(), key -> new ArrayList<>()).add(type.getSimpleName());
        }
        owners.forEach((row, daos) -> {
            if (daos.size() > 1) found.add(row + " is the row type of " + daos);
        });
        check("dao-row-type", found);
    }

    /**
     * Owner DAOs use what they inherit: the DAO itself, or a caller through its interface, uses a Base method that
     * reads or writes the row type (not only hand SQL under a Base class name).
     */
    @Test
    void ownerDaosUseTheirBase() {
        var used = new TreeSet<String>();
        for (var type : classes) {
            for (var call : type.getMethodCallsFromSelf()) {
                if (!BASE_METHODS.contains(call.getName())) continue;
                var owner = call.getTargetOwner();
                used.add(owner.getName());
            }
        }
        var found = new TreeSet<String>();
        for (var type : ownerDaos()) {
            boolean self = used.contains(type.getName());
            boolean viaInterface = type.getRawInterfaces().stream().anyMatch(api -> used.contains(api.getName()));
            if (!self && !viaInterface) found.add(type.getName());
        }
        check("dao-base-used", found);
    }

    /**
     * Service, BLO and DAO classes do not use a type declared inside another object's Service, BLO or DAO
     * interface (or class): data that crosses objects or layers is a top-level record of the model package. A
     * type nested in the class itself (or in its own interface: XxxDaoImpl may use XxxDao.Row) is allowed, and so are
     * the framework's own base types (Table.Access and the like), which belong to no business object.
     */
    @Test
    void noTypeNestedInAnotherObjectsInterface() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!(inLayer(type, "service") || inLayer(type, "blo") || inLayer(type, "dao"))) continue;
            if (type.getPackageName().startsWith("com.ekl.framework.")) continue;
            var self = outerClass(type);
            for (var dependency : type.getDirectDependenciesFromSelf()) {
                var target = dependency.getTargetClass();
                if (target.isArray()) target = target.getBaseComponentType();
                if (target.getEnclosingClass().isEmpty()) continue;
                var holder = outerClass(target);
                if (holder.getPackageName().startsWith("com.ekl.framework.")) continue;
                if (!(inLayer(holder, "service") || inLayer(holder, "blo") || inLayer(holder, "dao"))) continue;
                if (holder.equals(self) || ownInterface(self, holder)) continue;
                found.add(outer(type) + " -> " + target.getName().substring("com.ekl.".length()));
            }
        }
        check("nested-type", found);
    }

    /**
     * Business classes (service, blo, dao packages) know no HTTP: they throw the framework's business exceptions
     * (com.ekl.framework.exception), and GlobalExceptionHandler in the web layer is the one place that turns them
     * into HTTP answers. No ResponseStatusException, ErrorResponseException or HttpStatus there.
     */
    @Test
    void businessLayersThrowBusinessExceptionsNotHttp() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!(inLayer(type, "service") || inLayer(type, "blo") || inLayer(type, "dao"))) continue;
            for (var dependency : type.getDirectDependenciesFromSelf()) {
                var target = dependency.getTargetClass().getName();
                if (target.equals("org.springframework.web.server.ResponseStatusException")
                        || target.equals("org.springframework.web.ErrorResponseException")
                        || target.equals("org.springframework.http.HttpStatus")
                        || target.equals("org.springframework.http.HttpStatusCode")) {
                    found.add(outer(type) + " -> " + dependency.getTargetClass().getSimpleName());
                }
            }
        }
        check("http-in-business", found);
    }

    /**
     * Business classes are built by implementing interfaces and composing injected ones. The one inheritance allowed
     * is a framework template: a class in a service or blo package may extend only a com.ekl.framework Base class
     * (BaseServiceImpl, BaseCrudServiceImpl, BaseBloImpl, BaseCrudBloImpl), never another business class (exceptions
     * aside). The DAO base classes stay in com.ekl.framework.dao.
     */
    @Test
    void businessClassesInheritNothing() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!(inLayer(type, "service") || inLayer(type, "blo"))) continue;
            if (type.getPackageName().startsWith("com.ekl.framework.")) continue;
            if (type.isInterface() || type.isEnum() || type.isRecord() || type.isAnonymousClass()) continue;
            if (type.isAssignableTo(Throwable.class)) continue;
            var parent = type.getRawSuperclass();
            if (parent.isPresent() && !parent.get().getName().equals("java.lang.Object")
                    && !(parent.get().getPackageName().startsWith("com.ekl.framework.")
                    && parent.get().getSimpleName().startsWith("Base"))) {
                found.add(outer(type) + " extends " + parent.get().getName().substring(parent.get().getName().lastIndexOf('.') + 1));
            }
        }
        check("business-inheritance", found);
    }

    /**
     * A business class receives other beans through their interfaces: a constructor parameter of a com.ekl bean class
     * (an object Spring creates, not a value or a record) is a concrete-class injection. Framework technical classes
     * (com.ekl.framework) are outside this rule.
     */
    @Test
    void businessClassesInjectInterfaces() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (type.getPackageName().startsWith("com.ekl.framework.")) continue;
            if (type.isInterface() || type.isRecord() || type.isAnonymousClass()) continue;
            if (!bean(type)) continue;
            for (var constructor : type.getConstructors()) {
                for (var parameter : constructor.getRawParameterTypes()) {
                    if (parameter.getName().startsWith("com.ekl.") && !parameter.isInterface() && bean(parameter)) {
                        found.add(outer(type) + " <- " + parameter.getSimpleName());
                    }
                }
            }
        }
        check("concrete-injection", found);
    }

    private static boolean bean(JavaClass type) {
        return type.isMetaAnnotatedWith("org.springframework.stereotype.Component");
    }

    /**
     * The business areas (com.ekl.common.* and com.ekl.core.*: acl, document, issue, knowledge and the rest) depend on
     * each other in one direction only. Where the lower area needs something done by a higher one, it declares the
     * interface and the higher area implements it (for example acl's FolderPlacement, issue's KnowledgeReuse).
     */
    @Test
    void businessAreasHaveNoCycles() {
        com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices()
                .matching("com.ekl.(common|core).(*)..").should().beFreeOfCycles().check(classes);
        System.out.println("ARCH|area-cycle|0 known violation(s) left");
    }

    /** XxxDaoImpl and XxxDao, XxxBloImpl and XxxBlo, XxxServiceImpl and XxxService are one object. */
    private static boolean ownInterface(JavaClass self, JavaClass holder) {
        return self.getRawInterfaces().stream().anyMatch(api -> api.equals(holder))
                || holder.getRawInterfaces().stream().anyMatch(api -> api.equals(self));
    }

    private static final Set<String> BASE_METHODS = Set.of("findReadable", "findBySearch", "countBySearch", "insert",
            "insertReturning", "updateVersioned", "delete", "lockForUpdate", "findById", "append", "owned", "writer",
            "insertOrIgnore", "insertOrIgnoreIf", "upsert", "updateWhere", "deleteWhere");

    private static List<JavaClass> ownerDaos() {
        var owners = new ArrayList<JavaClass>();
        for (var type : classes) {
            if (!inLayer(type, "dao") || !type.isAnnotatedWith("org.springframework.stereotype.Repository")) continue;
            var parent = type.getRawSuperclass();
            if (parent.isEmpty()) continue;
            var name = parent.get().getName();
            if (name.equals("com.ekl.framework.dao.BaseDao") || name.equals("com.ekl.framework.dao.AppendOnlyDao")) {
                owners.add(type);
            }
        }
        return owners;
    }

    private static JavaClass rowType(JavaClass dao) {
        var parent = dao.getSuperclass();
        if (parent.isEmpty() || !(parent.get() instanceof com.tngtech.archunit.core.domain.JavaParameterizedType generic)) {
            return null;
        }
        var arguments = generic.getActualTypeArguments();
        return arguments.isEmpty() ? null : arguments.get(0).toErasure();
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
    /**
     * A list page is answered by the framework's CursorPage only: no own page record (a name ending in Page) outside
     * com.ekl.framework. Helpers that build pages (AuthorizedPage, a final class) are not page types.
     */
    @Test
    void pageTypesComeFromTheFramework() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (type.getPackageName().startsWith("com.ekl.framework.")) continue;
            if (type.isRecord() && type.getSimpleName().endsWith("Page")) found.add(type.getName());
        }
        org.assertj.core.api.Assertions.assertThat(found).as("page record outside the framework").isEmpty();
        System.out.println("ARCH|page-type|0 known violation(s) left");
    }

    /**
     * Controllers answer and read their own DTOs (records in the controller package), never a model record: the
     * handler's return type and request body hold no record from outside a controller package, except the framework's
     * page and command result. Maps and plain values (UUID, time and the like) need no DTO. No class outside a
     * controller package uses a controller's Request/Response DTO.
     */
    @Test
    void controllersSpeakInTheirOwnDtos() {
        var found = new TreeSet<String>();
        for (var type : classes) {
            if (!type.isAnnotatedWith(org.springframework.web.bind.annotation.RestController.class)) continue;
            for (var method : type.getMethods()) {
                if (!handler(method)) continue;
                for (var used : records(method.getReturnType())) {
                    found.add(outer(type) + "." + method.getName() + " returns " + used);
                }
                for (var parameter : method.getParameters()) {
                    if (!parameter.isAnnotatedWith(org.springframework.web.bind.annotation.RequestBody.class)) continue;
                    for (var used : records(parameter.getType())) {
                        found.add(outer(type) + "." + method.getName() + " reads " + used);
                    }
                }
            }
        }
        for (var type : classes) {
            if (type.getPackageName().endsWith(".controller")) continue;
            for (var dependency : type.getDirectDependenciesFromSelf()) {
                var target = dependency.getTargetClass();
                if (target.getPackageName().endsWith(".controller")
                        && (target.getSimpleName().endsWith("Request") || target.getSimpleName().endsWith("Response"))) {
                    found.add(outer(type) + " uses controller DTO " + target.getSimpleName());
                }
            }
        }
        org.assertj.core.api.Assertions.assertThat(found).as("controller speaking in a model").isEmpty();
        System.out.println("ARCH|controller-dto|0 known violation(s) left");
    }

    private static final Set<String> FRAMEWORK_ANSWERS = Set.of("com.ekl.framework.page.CursorPage",
            "com.ekl.framework.blo.CommandResult");

    private static boolean handler(com.tngtech.archunit.core.domain.JavaMethod method) {
        for (var annotation : List.of("Get", "Post", "Put", "Patch", "Delete", "Request")) {
            if (method.isAnnotatedWith("org.springframework.web.bind.annotation." + annotation + "Mapping")) return true;
        }
        return false;
    }

    /** The records from outside a controller package in the type and its type arguments. */
    private static Set<String> records(com.tngtech.archunit.core.domain.JavaType type) {
        var out = new TreeSet<String>();
        var raw = type.toErasure();
        if (raw.isArray()) raw = raw.getBaseComponentType();
        if (raw.isRecord() && raw.getPackageName().startsWith("com.ekl.") && !raw.getPackageName().endsWith(".controller")
                && !FRAMEWORK_ANSWERS.contains(raw.getName())) {
            out.add(raw.getName().substring("com.ekl.".length()));
        }
        if (type instanceof com.tngtech.archunit.core.domain.JavaParameterizedType parameterized) {
            for (var argument : parameterized.getActualTypeArguments()) out.addAll(records(argument));
        }
        return out;
    }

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
