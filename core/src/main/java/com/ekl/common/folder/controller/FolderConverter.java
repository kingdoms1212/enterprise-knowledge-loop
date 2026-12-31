// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.common.folder.controller;

import com.ekl.common.folder.FolderChange;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class FolderConverter {
    private FolderConverter() {
    }

    static FolderChange.Create model(FolderChangeCreateRequest r) {
        if (r == null) return null;
        return new FolderChange.Create(
                r.department(),
                r.parent(),
                r.name(),
                r.classification());
    }

    static FolderChange.Rename model(FolderChangeRenameRequest r) {
        if (r == null) return null;
        return new FolderChange.Rename(
                r.name(),
                r.expectedVersion());
    }
}
