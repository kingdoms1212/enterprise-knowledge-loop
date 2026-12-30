// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.folder.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.folder.FolderChange;

public interface FolderCommandService {
    CommandResult create(RequestActor actor, String key, FolderChange.Create input);

    CommandResult rename(RequestActor actor, UUID id, FolderChange.Rename input);

    void archive(RequestActor actor, UUID id);
}
