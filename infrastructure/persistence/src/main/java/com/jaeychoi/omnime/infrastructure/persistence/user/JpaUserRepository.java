package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * {@code @Transactional} 대신 {@link TransactionTemplate}를 쓴다. 애너테이션은 CGLIB 프록시를
 * 요구해서 이 클래스가 {@code final}일 수 없게 만든다. 포트 구현을 final로 유지하는 쪽을 택했다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaUserRepository implements UserRepository {

    /** V20이 만든 닉네임 유니크 인덱스. 어떤 제약이 깨졌는지는 이 이름으로만 구분된다. */
    private static final String NICKNAME_UNIQUE_INDEX = "ux_users_nickname";

    private final UserJpaRepository users;
    private final SocialIdentityJpaRepository identities;
    private final TransactionTemplate transactionTemplate;

    @Override
    public Optional<User> findById(UUID userId) {
        return users.findById(userId).map(UserEntity::toDomain);
    }

    @Override
    public Optional<User> findBySocial(SocialProvider provider, String subject) {
        return identities
                .findByProviderAndSubject(provider, subject)
                .flatMap(identity -> users.findById(identity.userId()))
                .map(UserEntity::toDomain);
    }

    @Override
    public boolean existsOtherUserWithNickname(Nickname nickname, UUID userId) {
        return users.existsNicknameOwnedByOtherUser(nickname.value(), userId);
    }

    @Override
    public Optional<SocialIdentity> findIdentityByUserId(UUID userId) {
        return identities.findByUserId(userId).map(SocialIdentityEntity::toDomain);
    }

    @Override
    public User register(User user, SocialIdentity identity) {
        // 사용자와 소셜 신원은 함께 저장되어야 한다. 하나만 남으면 로그인도 재가입도 불가능해진다.
        return transactionTemplate.execute(status -> {
            try {
                UserEntity saved = users.saveAndFlush(UserEntity.from(user));
                identities.saveAndFlush(SocialIdentityEntity.from(identity));
                return saved.toDomain();
            } catch (DataIntegrityViolationException e) {
                if (violatesNicknameUniqueness(e)) {
                    // 검사와 저장 사이에 다른 가입이 같은 닉네임을 가져갔다. 가입은 다음 후보로 다시 시도한다.
                    throw new NicknameAlreadyTakenException(user.nickname());
                }
                // (provider, subject) 유니크 제약. 가입 요청이 동시에 두 번 들어온 경우다.
                throw new SocialIdentityAlreadyRegisteredException(identity.provider());
            }
        });
    }

    @Override
    public User save(User user) {
        try {
            return users.saveAndFlush(UserEntity.from(user)).toDomain();
        } catch (DataIntegrityViolationException e) {
            if (violatesNicknameUniqueness(e)) {
                throw new NicknameAlreadyTakenException(user.nickname());
            }
            throw e;
        }
    }

    /**
     * users 행 하나만 지운다. social_identities/schedules/assets/interpretations는 V4 마이그레이션의
     * {@code ON DELETE CASCADE}가 지운다. 이 모듈은 그중 social_identities만 엔티티로 알고 있고
     * schedules/assets/interpretations는 아직 영속화 코드조차 없어서, 애플리케이션이 테이블을 하나씩
     * 나열해 지우는 방식은 여기서 성립하지 않는다.
     */
    @Override
    public void deleteById(UUID userId) {
        transactionTemplate.executeWithoutResult(
                status -> users.findById(userId).ifPresent(users::delete));
    }

    /** 드라이버가 남기는 원인 메시지에 깨진 인덱스 이름이 들어 있다. 이름을 모르면 제약을 구분할 수 없다. */
    private static boolean violatesNicknameUniqueness(DataIntegrityViolationException e) {
        String cause = e.getMostSpecificCause().getMessage();
        return cause != null && cause.contains(NICKNAME_UNIQUE_INDEX);
    }
}
