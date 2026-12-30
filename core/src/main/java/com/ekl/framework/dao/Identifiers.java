// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 표·칸 이름 검사
package com.ekl.framework.dao;

import java.util.regex.Pattern;

/** SQL identifiers the base queries write into SQL text: lower-case names only, never a value. */
final class Identifiers {
    private static final Pattern NAME = Pattern.compile("[a-z_][a-z0-9_]{0,62}");

    private Identifiers() {
    }

    static boolean valid(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    static String require(String name) {
        if (!valid(name)) throw new IllegalArgumentException("not a column name: " + name);
        return name;
    }

    /** {@code schema.table}, both parts plain names. */
    static String requireQualified(String name) {
        var parts = name == null ? new String[0] : name.split("\\.");
        if (parts.length != 2 || !valid(parts[0]) || !valid(parts[1])) {
            throw new IllegalArgumentException("not a table name: " + name);
        }
        return name;
    }

    /** camelCase record component name to snake_case column name. */
    static String column(String component) {
        var out = new StringBuilder();
        for (int i = 0; i < component.length(); i++) {
            var c = component.charAt(i);
            if (Character.isUpperCase(c)) out.append('_').append(Character.toLowerCase(c));
            else out.append(c);
        }
        return out.toString();
    }
}
