package com.jaeychoi.omnime.domain.user;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository {

    Optional<User> findById(UUID userId);

    Optional<User> findBySocial(SocialProvider provider, String subject);

    /** 이 사용자가 로그인에 쓰는 소셜 신원. 가입 경로가 소셜 하나뿐이라 사용자당 최대 한 건이다. */
    Optional<SocialIdentity> findIdentityByUserId(UUID userId);

    /** 사용자와 소셜 신원을 함께 저장한다. 둘 중 하나만 남는 상태를 만들지 않는다. */
    User register(User user, SocialIdentity identity);

    /** 이미 존재하는 사용자의 변경 사항을 저장한다. */
    User save(User user);

    /**
     * 사용자를 지운다. 소셜 신원 등 그 사용자가 소유한 데이터도 함께 지워져야 한다.
     *
     * <p>이미 없는 사용자에 대해서는 조용히 아무 일도 하지 않는다. 존재 확인은 호출하는 유스케이스가
     * 먼저 한다.
     */
    void deleteById(UUID userId);
}
