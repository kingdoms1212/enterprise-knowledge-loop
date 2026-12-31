// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 다음 판 받기(Service) → 성격 제안 모델 호출(트랜잭션 밖) → 저장(Service)
package com.ekl.core.document.flow;

import com.ekl.core.ai.DocumentCategoryPort;
import com.ekl.core.document.DocumentCategory;

/** The category suggestion of one parsed version: no transaction here; each database step is its own Service call. */
public interface DocumentCategoryFlow {
    /** Takes the next version no server works on, asks the model and stores the suggestion. False when there was none. */
    boolean runNext();

    /** The model step alone (no database). */
    DocumentCategoryPort.CategorySuggestion suggest(DocumentCategory.Job job);
}
