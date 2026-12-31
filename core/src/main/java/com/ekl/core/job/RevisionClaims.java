// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S070] 2026-12-26 배경 LLM 작업(임베딩·형태소·그래프)이 같은 개정을 서버끼리 겹쳐 처리하지 않게 처리 중 표시
// [S108] 2027-01-01 flow 패키지의 배경 작업 흐름이 쓰도록 공개
package com.ekl.core.job;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import com.ekl.framework.cluster.ClusterMarks;

/**
 * Which revision a background worker takes next, across servers. A worker marks the revision before it calls a model
 * ("in progress" for {@code lease}); a server that finds it marked skips it. A failed revision keeps its mark for the
 * backoff, so no server retries it before then. Saving stays safe on its own (conflicts are ignored); the mark only
 * keeps two servers from paying for the same model call.
 *
 * <p>The marks live in the cluster (Redis with several servers); this class only remembers, for a short while, which
 * revisions it found marked, so the next query can leave them out.
 */
public final class RevisionClaims {
    /** How many marked revisions one poll steps over before it gives up until the next poll. */
    static final int TRIES = 8;
    /** How long a revision found marked by another server is left out of this server's queries. */
    static final Duration SEEN = Duration.ofSeconds(30);
    private final ClusterMarks marks;
    private final String kind;
    private final Duration lease;
    private final Clock clock;
    private final Map<UUID, Instant> skipped = new LinkedHashMap<>();

    public RevisionClaims(ClusterMarks marks, String kind, Duration lease) {
        this(marks, kind, lease, Clock.systemUTC());
    }

    RevisionClaims(ClusterMarks marks, String kind, Duration lease, Clock clock) {
        this.marks = marks;
        this.kind = kind;
        this.lease = lease;
        this.clock = clock;
    }

    /** The next revision no server is working on or resting, marked as this server's, or empty. */
    public synchronized <T> Optional<T> next(Function<List<UUID>, Optional<T>> query, Function<T, UUID> revision) {
        var now = clock.instant();
        skipped.values().removeIf(until -> !until.isAfter(now));
        for (int attempt = 0; attempt < TRIES; attempt++) {
            var candidate = query.apply(List.copyOf(skipped.keySet()));
            if (candidate.isEmpty()) return candidate;
            var id = revision.apply(candidate.get());
            if (marks.markIfAbsent(key(id), lease)) return candidate;
            skipped.put(id, now.plus(SEEN));
            if (skipped.size() > 10_000) skipped.remove(skipped.keySet().iterator().next());
        }
        return Optional.empty();
    }

    /**
     * The work on {@code revision} is saved. The mark stays a little longer: a server that read the revision as pending
     * just before the save must not take it again.
     */
    public void done(UUID revision) {
        marks.mark(key(revision), SEEN);
    }

    /** The work failed: no server retries {@code revision} before {@code backoff}. */
    public synchronized void failed(UUID revision, Duration backoff) {
        marks.mark(key(revision), backoff);
        skipped.put(revision, clock.instant().plus(backoff));
    }

    /** The work could not start (no free generation slot): give the revision back without a backoff. */
    public void release(UUID revision) {
        marks.clear(key(revision));
    }

    private String key(UUID revision) {
        return "work:" + kind + ":" + revision;
    }
}
