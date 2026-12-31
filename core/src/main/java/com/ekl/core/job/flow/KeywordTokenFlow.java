// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 다음 작업 받기(Service) → 형태소 모델 호출(트랜잭션 밖) → 저장(Service)
package com.ekl.core.job.flow;

import java.util.Map;
import java.util.UUID;

import com.ekl.core.job.DocumentIndexJob.PendingTokens;

/** The keyword tokens of one revision: no transaction here; each database step is its own Service call. */
public interface KeywordTokenFlow {
    /** Takes the next revision no server works on, tokenizes and stores it. False when there was none. */
    boolean runNext();

    /** The model step alone (no database): the morpheme analyzer, chunk by chunk in batches. */
    Map<UUID, String> tokenize(PendingTokens pending);
}
