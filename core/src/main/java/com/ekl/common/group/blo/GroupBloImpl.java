// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.group.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.common.group.GroupSummary;
import com.ekl.common.group.dao.GroupDao;
import org.springframework.stereotype.Component;

@Component
class GroupBloImpl implements GroupBlo {
    private final GroupDao dao;

    GroupBloImpl(GroupDao dao) {
        this.dao = dao;
    }

    @Override
    public List<GroupSummary> findActiveGroups(UUID organizationId, UUID assignmentId) {
        if (!(organizationId != null && assignmentId != null)) {
            return List.of();
        }
        return dao.findActiveGroups(organizationId, assignmentId);
    }
}
