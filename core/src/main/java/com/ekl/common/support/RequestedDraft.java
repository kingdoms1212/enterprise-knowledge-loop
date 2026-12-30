// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S060] 2026-12-09 DAO 안의 record가 Service·Controller API로 새어 나가던 것을 모듈 모델로 옮김
package com.ekl.common.support;

import java.util.UUID;

/** A closed issue whose AI knowledge draft was requested and is waiting for the draft worker. */
/** [S073] lease: this server holds the job until then; attempts: claims so far, this one included. */
public record RequestedDraft(UUID event, UUID issueId, UUID lease, int attempts) {
}
