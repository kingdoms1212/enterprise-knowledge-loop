// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.common.folder.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.folder.FolderChange;

public interface FolderCommandBlo {
    CommandResult create(SessionContext session, String key, FolderChange.Create input);

    CommandResult rename(SessionContext session, UUID id, FolderChange.Rename input);

    void archive(SessionContext session, UUID id);
}
