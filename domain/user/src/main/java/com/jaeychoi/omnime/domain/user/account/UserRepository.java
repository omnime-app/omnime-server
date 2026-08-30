package com.jaeychoi.omnime.domain.user.account;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

public interface UserRepository {

    Optional<User> findById(UUID userId);

    Optional<User> findBySocial(SocialProvider provider, String subject);

    /**
     * {@code userId} 를 뺀 나머지 사용자 중에 이 닉네임을 쓰는 사람이 있는지. 대소문자와 유니코드
     * 정규화 차이를 무시하고 비교한다 — 판정 기준은 {@code ux_users_nickname} 인덱스의 표현식이다.
     *
     * <p>자기 자신을 빼는 이유는 "지금 쓰는 이름으로 바꾸기"가 충돌이 아니기 때문이다. 아직 저장되지
     * 않은 사용자의 id를 넘기면 그냥 전체 조회가 된다.
     */
    boolean existsOtherUserWithNickname(Nickname nickname, UUID userId);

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
