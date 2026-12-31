// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S097] 2027-01-01 SHA-256 계산을 원본 저장소에서 떼어 기술 공통층으로
package com.ekl.framework.util;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class Hashes {
    private Hashes() {
    }

    public static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
