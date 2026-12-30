// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S017] 2026-11-29 로그인 실패 반복 시 일시 잠금
// [S066] 2026-12-20 세션과 세션 문맥을 DB에서 Redis로 이전
// [S091] 2026-12-30 표 소유: 로그인 실패 표만(계정 조회는 AccountQueryDao)
package com.ekl.common.auth.dao;

import java.util.Optional;
import java.util.UUID;


/** The owner of failed sign-in counts. */
public interface LoginDao {
    /** True while sign-in for this subject is temporarily locked after repeated failures. */
    boolean locked(UUID organizationId, byte[] subject);

    void recordFailure(UUID organizationId, byte[] subject, int maxFailures, long windowSeconds, long lockSeconds);

    void clearFailures(UUID organizationId, byte[] subject);

}
