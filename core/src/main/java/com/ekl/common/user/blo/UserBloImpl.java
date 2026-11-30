// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.user.blo;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.user.ActiveUser;
import com.ekl.common.user.dao.UserDao;
import org.springframework.stereotype.Component;

@Component
class UserBloImpl implements UserBlo {
    private final UserDao dao;

    UserBloImpl(UserDao dao) {
        this.dao = dao;
    }

    @Override
    public Optional<ActiveUser> findActiveUser(UUID organizationId, UUID accountId) {
        if (!(organizationId != null && accountId != null)) {
            return Optional.empty();
        }
        return dao.findActiveUser(organizationId, accountId);
    }
}
