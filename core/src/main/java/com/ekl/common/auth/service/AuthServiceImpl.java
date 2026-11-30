// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.auth.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.auth.AssignmentSummary;
import com.ekl.common.auth.blo.AuthBlo;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

@Service
class AuthServiceImpl implements AuthService {
    private final AuthBlo blo;

    AuthServiceImpl(AuthBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AssignmentSummary> findActiveAssignments(UUID organizationId, UUID accountId) {
        return blo.findActiveAssignments(organizationId, accountId);
    }
}
