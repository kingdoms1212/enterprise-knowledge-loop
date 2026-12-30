// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 조회 결과를 record로 자동 변환
package com.ekl.framework.dao;

import java.lang.reflect.Constructor;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.RowMapper;

/**
 * Maps a row to the record by column name. Columns the statement did not select leave the component null (0 or
 * false for primitives, like {@code ResultSet.getLong} for SQL NULL).
 */
final class RecordMapper<T extends Record> implements RowMapper<T> {
    private static final Map<Class<?>, Class<?>> BOXED = Map.of(int.class, Integer.class, long.class, Long.class,
            boolean.class, Boolean.class, short.class, Short.class, double.class, Double.class, float.class, Float.class);
    private final Class<T> type;
    private final RecordComponent[] components;
    private final List<String> columns;
    private final Constructor<T> constructor;

    RecordMapper(Class<T> type) {
        this.type = type;
        this.components = type.getRecordComponents();
        if (components == null) throw new IllegalArgumentException(type + " is not a record");
        this.columns = Arrays.stream(components).map(RecordMapper::column).toList();
        try {
            this.constructor = type.getDeclaredConstructor(Arrays.stream(components).map(RecordComponent::getType)
                    .toArray(Class<?>[]::new));
            this.constructor.setAccessible(true);
        } catch (NoSuchMethodException failure) {
            throw new IllegalStateException(type + ": no canonical constructor", failure);
        }
    }

    static String column(RecordComponent component) {
        var named = component.getAnnotation(Column.class);
        return named != null ? Identifiers.require(named.value()) : Identifiers.column(component.getName());
    }

    List<String> columns() {
        return columns;
    }

    Object value(T row, String column) {
        int index = columns.indexOf(column);
        if (index < 0) throw new IllegalArgumentException(type.getSimpleName() + " has no " + column);
        try {
            var accessor = components[index].getAccessor();
            accessor.setAccessible(true);
            return accessor.invoke(row);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Override
    public T mapRow(ResultSet row, int rowNum) throws SQLException {
        var meta = row.getMetaData();
        Set<String> present = new HashSet<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) present.add(meta.getColumnLabel(i));
        var arguments = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            var component = components[i];
            var javaType = component.getType();
            var name = columns.get(i);
            Object value = present.contains(name) ? read(row, name, component) : null;
            if (value == null && javaType.isPrimitive()) value = zero(javaType);
            arguments[i] = value;
        }
        try {
            return constructor.newInstance(arguments);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(type.getSimpleName() + ": cannot build from row", failure);
        }
    }

    private static Object read(ResultSet row, String name, RecordComponent component) throws SQLException {
        var javaType = component.getType();
        if (javaType == List.class) {
            Array array = row.getArray(name);
            if (array == null) return null;
            var values = new ArrayList<Object>(Arrays.asList((Object[]) array.getArray()));
            var element = component.getGenericType() instanceof ParameterizedType generic
                    ? generic.getActualTypeArguments()[0] : Object.class;
            if (element == java.util.UUID.class) {
                values.replaceAll(value -> value == null || value instanceof java.util.UUID ? value
                        : java.util.UUID.fromString(value.toString()));
            }
            return List.copyOf(values);
        }
        if (javaType == byte[].class) return row.getBytes(name);
        if (javaType.isEnum()) {
            var text = row.getString(name);
            return text == null ? null : enumValue(javaType, text);
        }
        return row.getObject(name, BOXED.getOrDefault(javaType, javaType));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumValue(Class<?> type, String text) {
        return Enum.valueOf((Class) type, text);
    }

    private static Object zero(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == long.class) return 0L;
        if (type == short.class) return (short) 0;
        if (type == double.class) return 0d;
        if (type == float.class) return 0f;
        return 0;
    }
}
