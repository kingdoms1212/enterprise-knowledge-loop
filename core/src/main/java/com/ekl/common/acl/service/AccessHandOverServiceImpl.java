// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S060] 2026-12-09 조직 승계가 acl DAO를 직접 부르던 부분을 acl 모듈 안으로 옮김 (모듈 경계)
package com.ekl.common.acl.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.blo.AccessHandOverBlo;
import com.ekl.framework.session.SessionContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class AccessHandOverServiceImpl implements AccessHandOverService {
    private final AccessHandOverBlo blo;

    AccessHandOverServiceImpl(AccessHandOverBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<UUID> person(UUID organization, UUID account) {
        return blo.person(organization, account);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public boolean authorIsPerson(UUID author, UUID person) {
        return blo.authorIsPerson(author, person);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handOver(SessionContext session, UUID event, UUID from, UUID to, List<UUID> transferred) {
        blo.handOver(session, event, from, to, transferred);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void audit(SessionContext session, UUID resource, String type, String action, String reason) {
        blo.audit(session, resource, type, action, reason);
    }
}
