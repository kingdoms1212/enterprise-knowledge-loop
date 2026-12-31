// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S097] 2027-01-01 원본 저장소를 인터페이스로: 업무층은 BlobStore만 주입받고 구현(로컬 디스크)은 바꿀 수 있게
package com.ekl.common.support.blob;

import java.io.IOException;

/**
 * Where uploaded originals and raw sensitive text are kept. Business classes inject this interface; the local-disk
 * store ({@link LocalBlobStore}) is today's implementation.
 */
public interface BlobStore {
    /** Stores the bytes under a new key; inside a transaction, removed again if that transaction rolls back. */
    String store(byte[] bytes);

    /** The stored bytes, at most {@code maxBytes} (an IOException beyond that). */
    byte[] read(String key, int maxBytes) throws IOException;
}
