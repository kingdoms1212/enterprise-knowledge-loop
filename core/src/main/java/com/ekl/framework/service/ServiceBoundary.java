// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션·로그 AOP가 같이 쓰는 경계: Service 인터페이스를 구현한 service 패키지 클래스, 트랜잭션 없는 flow
package com.ekl.framework.service;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.springframework.util.ClassUtils;

/**
 * Where the cross-cutting concerns attach, as Spring attaches them: to the interface a class is injected by.
 *
 * <ul>
 * <li>A <b>Service</b> is a class in a {@code ..service} package of com.ekl that implements an interface named
 * {@code *Service}; a Service method is a public method declared by one of those interfaces. Transactions and the
 * service log attach here.</li>
 * <li>A <b>flow</b> is a class in a {@code ..flow} package that implements an interface named {@code *Flow}: the
 * order of Service calls and model calls with no transaction (a model may answer for tens of seconds). Only the log
 * attaches here.</li>
 * </ul>
 */
public final class ServiceBoundary {
    private ServiceBoundary() {
    }

    public static boolean isService(Class<?> type) {
        return inPackage(type, ".service") && implementsNamed(type, "Service");
    }

    public static boolean isFlow(Class<?> type) {
        return inPackage(type, ".flow") && implementsNamed(type, "Flow");
    }

    /** A public method the class's {@code *Service} interface declares. */
    public static boolean isServiceMethod(Method method, Class<?> type) {
        return isService(type) && declaredBy(method, type, "Service");
    }

    /** A public method the class's {@code *Flow} interface declares. */
    public static boolean isFlowMethod(Method method, Class<?> type) {
        return isFlow(type) && declaredBy(method, type, "Flow");
    }

    private static boolean inPackage(Class<?> type, String suffix) {
        var name = type.getPackageName();
        return !type.isInterface() && name.startsWith("com.ekl.") && name.endsWith(suffix);
    }

    private static boolean implementsNamed(Class<?> type, String suffix) {
        return ClassUtils.getAllInterfacesForClassAsSet(type).stream().anyMatch(face -> named(face, suffix));
    }

    private static boolean declaredBy(Method method, Class<?> type, String suffix) {
        if (!Modifier.isPublic(method.getModifiers()) || Modifier.isStatic(method.getModifiers())) return false;
        return ClassUtils.getAllInterfacesForClassAsSet(type).stream().anyMatch(face -> named(face, suffix)
                && ClassUtils.hasMethod(face, method.getName(), method.getParameterTypes()));
    }

    private static boolean named(Class<?> face, String suffix) {
        return face.getName().startsWith("com.ekl.") && face.getSimpleName().endsWith(suffix);
    }
}
