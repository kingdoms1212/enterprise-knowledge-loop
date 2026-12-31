// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.blo;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.UnprocessableException;


public final class CommandRules {
    private CommandRules() {
    }

    public static String required(String text, int maximumLength) {
        if (text == null || text.isBlank() || text.length() > maximumLength) {
            throw new UnprocessableException();
        }
        return text.strip();
    }

    public static void requireVersion(long actual, Long expected) {
        if (expected == null || expected < 0) {
            throw new UnprocessableException();
        }
        if (actual != expected) {
            throw new ConflictException();
        }
    }

    public static byte[] digest(Object... fields) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (var field : fields) {
                byte[] value = field == null ? null : field instanceof byte[] bytes
                        ? bytes : field.toString().getBytes(StandardCharsets.UTF_8);
                digest.update(ByteBuffer.allocate(4).putInt(value == null ? -1 : value.length).array());
                if (value != null) {
                    digest.update(value);
                }
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
