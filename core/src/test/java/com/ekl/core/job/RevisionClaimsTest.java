// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S070] 2026-12-26 배경 LLM 작업 처리 중 표시: 서버 두 대가 같은 개정을 집지 않는지
package com.ekl.core.job;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.cluster.LocalCluster;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RevisionClaimsTest {
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();
    private final List<UUID> pending = new ArrayList<>(List.of(first, second));
    /** One shared mark store; two claim objects stand for two servers polling at the same time. */
    private final LocalCluster shared = new LocalCluster();
    private final RevisionClaims serverA = new RevisionClaims(shared, "graph", Duration.ofMinutes(10));
    private final RevisionClaims serverB = new RevisionClaims(shared, "graph", Duration.ofMinutes(10));

    private Optional<UUID> oldest(List<UUID> skipped) {
        return pending.stream().filter(id -> !skipped.contains(id)).findFirst();
    }

    @Test
    void twoServersTakeDifferentRevisions() {
        assertThat(serverA.next(this::oldest, id -> id)).contains(first);
        assertThat(serverB.next(this::oldest, id -> id)).as("first is in progress on A").contains(second);
        assertThat(serverB.next(this::oldest, id -> id)).as("nothing left").isEmpty();
    }

    @Test
    void aFailedRevisionRestsOnEveryServer() {
        assertThat(serverA.next(this::oldest, id -> id)).contains(first);
        serverA.failed(first, Duration.ofMinutes(5));
        pending.remove(second);
        assertThat(serverB.next(this::oldest, id -> id)).as("A's backoff holds on B").isEmpty();
        assertThat(serverA.next(this::oldest, id -> id)).isEmpty();
    }

    @Test
    void aSavedRevisionIsNotTakenAgainByASlowReader() {
        assertThat(serverA.next(this::oldest, id -> id)).contains(first);
        serverA.done(first);
        // B read "first" as pending just before A saved it
        assertThat(serverB.next(skipped -> skipped.contains(first) ? Optional.empty() : Optional.of(first), id -> id))
                .isEmpty();
    }

    @Test
    void aRevisionGivenBackIsTakenAtOnce() {
        assertThat(serverA.next(this::oldest, id -> id)).contains(first);
        serverA.release(first);
        assertThat(serverB.next(this::oldest, id -> id)).contains(first);
    }

    @Test
    void onePollStepsOverAtMostAFewMarkedRevisions() {
        pending.clear();
        for (int i = 0; i < RevisionClaims.TRIES + 2; i++) pending.add(UUID.randomUUID());
        for (var id : pending) shared.markIfAbsent("work:graph:" + id, Duration.ofMinutes(10));
        var queries = new int[1];
        assertThat(serverA.next(skipped -> {
            queries[0]++;
            return oldest(skipped);
        }, id -> id)).isEmpty();
        assertThat(queries[0]).isEqualTo(RevisionClaims.TRIES);
    }
}
