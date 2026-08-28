package com.jaeychoi.omnime.domain.user;

import java.util.Optional;

public interface UserRepository {

    Optional<User> findById(java.util.UUID userId);

    Optional<User> findBySocial(SocialProvider provider, String subject);

    /** 사용자와 소셜 신원을 함께 저장한다. 둘 중 하나만 남는 상태를 만들지 않는다. */
    User register(User user, SocialIdentity identity);

    /** 이미 존재하는 사용자의 변경 사항을 저장한다. */
    User save(User user);
}
