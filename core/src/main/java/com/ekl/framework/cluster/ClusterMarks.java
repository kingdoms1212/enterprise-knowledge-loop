// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

import java.time.Duration;

/** Short-lived "in progress" marks shared by servers, such as the same person asking the same question twice. */
public interface ClusterMarks {

    /** Sets {@code key} for {@code ttl} unless it is already set. Returns whether this call set it. */
    boolean markIfAbsent(String key, Duration ttl);

    /** [S070] Sets {@code key} for {@code ttl} whether or not it is set, such as "skip this revision for a while". */
    void mark(String key, Duration ttl);

    /** Removes {@code key} early, when the work it marked has finished. */
    void clear(String key);
}
