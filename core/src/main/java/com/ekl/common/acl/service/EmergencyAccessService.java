// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.EmergencyAccess;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;

public interface EmergencyAccessService {
    CommandResult request(RequestActor actor, EmergencyAccess.Request input);
    List<EmergencyAccess.Item> list(RequestActor actor, String state);
    CommandResult decide(RequestActor actor, UUID id, EmergencyAccess.Decision input);
    CommandResult revoke(RequestActor actor, UUID id, EmergencyAccess.Close input);
    CommandResult cancel(RequestActor actor, UUID id, EmergencyAccess.Close input);
}
