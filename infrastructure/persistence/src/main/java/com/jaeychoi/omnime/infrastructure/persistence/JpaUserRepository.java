package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.SocialIdentity;
import com.jaeychoi.omnime.domain.user.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.SocialProvider;
import com.jaeychoi.omnime.domain.user.User;
import com.jaeychoi.omnime.domain.user.UserRepository;

/**
 * {@code @Transactional} 대신 {@link TransactionTemplate}를 쓴다. 애너테이션은 CGLIB 프록시를
 * 요구해서 이 클래스가 {@code final}일 수 없게 만든다. 포트 구현을 final로 유지하는 쪽을 택했다.
 */
final class JpaUserRepository implements UserRepository {

    private final UserJpaRepository users;
    private final SocialIdentityJpaRepository identities;
    private final TransactionTemplate transactionTemplate;

    JpaUserRepository(
            UserJpaRepository users, SocialIdentityJpaRepository identities, TransactionTemplate transactionTemplate) {
        this.users = users;
        this.identities = identities;
        this.transactionTemplate = transactionTemplate;
    }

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
    public User register(User user, SocialIdentity identity) {
        // 사용자와 소셜 신원은 함께 저장되어야 한다. 하나만 남으면 로그인도 재가입도 불가능해진다.
        return transactionTemplate.execute(status -> {
            try {
                UserEntity saved = users.saveAndFlush(UserEntity.from(user));
                identities.saveAndFlush(SocialIdentityEntity.from(identity));
                return saved.toDomain();
            } catch (DataIntegrityViolationException e) {
                // (provider, subject) 유니크 제약. 가입 요청이 동시에 두 번 들어온 경우다.
                throw new SocialIdentityAlreadyRegisteredException(identity.provider());
            }
        });
    }

    @Override
    public User save(User user) {
        return users.saveAndFlush(UserEntity.from(user)).toDomain();
    }
}
