package com.ekl.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every controller DTO answers or reads exactly the JSON its model did before the DTOs: for each pair in
 * controller-dto-pairs.txt a filled model and its DTO give the same JSON (names, nesting, values). A response pair
 * converts model → DTO; a request pair reads the same JSON into the DTO and converts it, and must equal reading it
 * into the model directly.
 */
class ControllerDtoShapeTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void controllerDtosKeepTheModelsJson() throws Exception {
        var failures = new ArrayList<String>();
        int checked = 0;
        for (var line : pairs()) {
            var part = line.split("\\|");
            var model = Class.forName(part[1]);
            var dto = Class.forName(part[2]);
            var converter = Class.forName(part[3]);
            var sample = sample(model, model, 0);
            String expected = JSON.writeValueAsString(sample);
            String actual;
            if (part[0].equals("ret")) {
                actual = JSON.writeValueAsString(invoke(converter, "response", model, sample));
            } else {
                // What the controller got before: the request JSON read straight into the model.
                var json = expected;
                expected = JSON.writeValueAsString(JSON.readValue(json, model));
                var read = JSON.readValue(json, dto);
                actual = JSON.writeValueAsString(invoke(converter, "model", dto, read));
            }
            if (!expected.equals(actual)) failures.add(part[2] + "\n  model " + expected + "\n  dto   " + actual);
            checked++;
        }
        System.out.println("DTO-SHAPE|" + checked + " pair(s) checked");
        assertThat(checked).isGreaterThan(100);
        assertThat(failures).as("DTO JSON differs from the model's").isEmpty();
    }

    private static Object invoke(Class<?> converter, String name, Class<?> parameter, Object value) throws Exception {
        Method method = converter.getDeclaredMethod(name, parameter);
        method.setAccessible(true);
        return method.invoke(null, value);
    }

    private static List<String> pairs() throws Exception {
        try (var in = ControllerDtoShapeTest.class.getResourceAsStream("controller-dto-pairs.txt");
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
        }
    }

    private static int counter;

    /** A value of the type with every component filled (one element in each list), distinct where it can be. */
    private static Object sample(Type type, Class<?> owner, int depth) throws Exception {
        Class<?> raw = type instanceof ParameterizedType p ? (Class<?>) p.getRawType() : (Class<?>) type;
        int n = ++counter;
        if (raw == String.class) return "s" + n;
        if (raw == UUID.class) return new UUID(0, n);
        if (raw == int.class || raw == Integer.class) return n;
        if (raw == long.class || raw == Long.class) return (long) n;
        if (raw == short.class || raw == Short.class) return (short) n;
        if (raw == double.class || raw == Double.class) return n + 0.5;
        if (raw == float.class || raw == Float.class) return n + 0.25f;
        if (raw == boolean.class || raw == Boolean.class) return n % 2 == 0;
        if (raw == BigDecimal.class) return BigDecimal.valueOf(n, 1);
        if (raw == OffsetDateTime.class) return OffsetDateTime.parse("2026-12-31T08:00:00+09:00").plusSeconds(n);
        if (raw == Instant.class) return Instant.parse("2026-12-31T00:00:00Z").plusSeconds(n);
        if (raw == LocalDate.class) return LocalDate.parse("2026-12-31").plusDays(n);
        if (raw == Duration.class) return Duration.ofSeconds(n);
        if (raw.isEnum()) return raw.getEnumConstants()[0];
        if (raw == Object.class) return "o" + n;
        if (raw.isArray()) {
            var array = java.lang.reflect.Array.newInstance(raw.getComponentType(), 1);
            java.lang.reflect.Array.set(array, 0, sample(raw.getComponentType(), owner, depth + 1));
            return array;
        }
        if (type instanceof ParameterizedType p) {
            var args = p.getActualTypeArguments();
            if (List.class.isAssignableFrom(raw) || raw == Collection.class || Set.class.isAssignableFrom(raw)) {
                var element = depth > 4 ? null : sample(args[0], owner, depth + 1);
                var values = element == null ? List.of() : List.of(element);
                return Set.class.isAssignableFrom(raw) ? new LinkedHashSet<>(values) : values;
            }
            if (Map.class.isAssignableFrom(raw)) {
                var map = new LinkedHashMap<Object, Object>();
                if (depth <= 4) map.put(sample(args[0], owner, depth + 1), sample(args[1], owner, depth + 1));
                return map;
            }
            if (raw == Optional.class) return Optional.ofNullable(sample(args[0], owner, depth + 1));
        }
        if (raw.isRecord()) {
            if (depth > 4) return null;
            RecordComponent[] components = raw.getRecordComponents();
            var types = new Class<?>[components.length];
            var values = new Object[components.length];
            for (int i = 0; i < components.length; i++) {
                types[i] = components[i].getType();
                values[i] = sample(components[i].getGenericType(), raw, depth + 1);
            }
            var constructor = raw.getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return constructor.newInstance(values);
        }
        return null;
    }
}
