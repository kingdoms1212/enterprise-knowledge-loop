// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 목록·맵·ResponseEntity 안의 값을 바꾸는 공통 도구
package com.ekl.framework.web;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.springframework.http.ResponseEntity;

/** Changes the values inside a list, set, map or ResponseEntity and keeps the rest (order, nulls, status, headers). */
public final class Convert {
    private Convert() {
    }

    public static <T, R> List<R> list(List<T> values, Function<? super T, ? extends R> convert) {
        return values == null ? null : values.stream().<R>map(convert).toList();
    }

    public static <T, R> Set<R> set(Set<T> values, Function<? super T, ? extends R> convert) {
        if (values == null) return null;
        var out = new LinkedHashSet<R>();
        for (var value : values) out.add(convert.apply(value));
        return out;
    }

    public static <K, T, R> Map<K, R> values(Map<K, T> values, Function<? super T, ? extends R> convert) {
        if (values == null) return null;
        var out = new LinkedHashMap<K, R>();
        values.forEach((key, value) -> out.put(key, convert.apply(value)));
        return out;
    }

    /** The same status and headers, the body converted (no body stays no body). */
    public static <T, R> ResponseEntity<R> entity(ResponseEntity<T> entity, Function<? super T, ? extends R> convert) {
        var body = entity.getBody();
        return ResponseEntity.status(entity.getStatusCode()).headers(entity.getHeaders())
                .body(body == null ? null : convert.apply(body));
    }
}
