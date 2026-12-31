// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 다음 작업 받기(Service, 짧은 트랜잭션) → 모델 호출(트랜잭션 밖) → 저장(Service, 짧은 트랜잭션)
package com.ekl.core.job.flow;

import com.ekl.core.ai.GraphExtractionPort.ExtractedGraph;
import com.ekl.core.job.GraphExtractionJob;

/** The graph extraction of one revision: no transaction here; each database step is its own Service call. */
public interface GraphExtractionFlow {
    /** Takes the next revision no server works on, extracts and stores its graph. False when there was none. */
    boolean runNext();

    /** The model step alone (no database): the extraction model reads the job's text. */
    ExtractedGraph extract(GraphExtractionJob job);
}
