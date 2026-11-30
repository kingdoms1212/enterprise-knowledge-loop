// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.group.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.group.GroupSummary;
import com.ekl.common.group.blo.GroupBlo;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

@Service
class GroupServiceImpl implements GroupService {
    private final GroupBlo blo;

    GroupServiceImpl(GroupBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroupSummary> findActiveGroups(UUID organizationId, UUID assignmentId) {
        return blo.findActiveGroups(organizationId, assignmentId);
    }
}
