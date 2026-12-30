// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.common.acl.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.NoReader;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;

public interface NoReaderBlo {
    /** Runs inside the caller's transaction after an ACL replacement or organization change. */
    int check(UUID organization, List<UUID> resources, String detectedBy, UUID sourceEvent);
    List<UUID> organizations();
    int daily(UUID organization);
    List<NoReader.Item> list(SessionContext session);
    CommandResult resolve(SessionContext session, UUID id, NoReader.Resolve input);
}
