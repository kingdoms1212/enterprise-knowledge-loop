// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

import java.util.function.Consumer;

/**
 * Messages to every server, such as "clear the cached session context of this account" after a permission change.
 * Delivery is at most once: a listener must treat a missed message as covered by the cache's own expiry.
 */
public interface ClusterEvents {

    void publish(String channel, String message);

    void subscribe(String channel, Consumer<String> listener);
}
