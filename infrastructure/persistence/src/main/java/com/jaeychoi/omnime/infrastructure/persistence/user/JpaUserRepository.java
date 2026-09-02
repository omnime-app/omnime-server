package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.ZoneOffset;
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
        return users.findByIdAndDeletedAtIsNull(userId).map(UserEntity::toDomain);
    }

    @Override
    public Optional<User> findBySocial(SocialProvider provider, String subject) {
        return identities
                .findByProviderAndSubject(provider, subject)
                .flatMap(identity -> users.findByIdAndDeletedAtIsNull(identity.userId()))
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
     * <b>행을 지우지 않는다.</b> 지우면 열네 개 표가 {@code ON DELETE CASCADE}로 함께 사라지고, 그러면
     * 탈퇴한 사람이 남긴 기록도 없어진다.
     *
     * <p>대신 표시를 남기고 유니크가 걸린 값에 접두어를 붙인다. 접두어는 탈퇴 건마다 다른 값이라,
     * 같은 닉네임으로 두 사람이 탈퇴해도 서로 부딪히지 않는다.
     *
     * <p>둘을 한 트랜잭션에 묶는다. 닉네임만 풀리고 소셜 신원이 그대로 남으면 <b>같은 계정으로 다시
     * 가입할 수 없는</b> 상태가 된다.
     */
    @Override
    public void softDeleteById(UUID userId, Instant deletedAt) {
        String prefix = withdrawalPrefix();
        transactionTemplate.executeWithoutResult(status -> {
            if (users.softDelete(userId, prefix, deletedAt.atOffset(ZoneOffset.UTC)) == 0) {
                // 이미 탈퇴한 행이다. 두 번 부르면 접두어가 두 겹으로 붙으므로 신원도 건드리지 않는다.
                return;
            }
            identities.detachWithdrawn(userId, prefix);
        });
    }

    /** {@code delete-<uuid 앞 8자리>-}. 짧게 쓰는 이유는 닉네임 컬럼이 50자뿐이기 때문이다. */
    private static String withdrawalPrefix() {
        return "delete-" + UUID.randomUUID().toString().substring(0, 8) + "-";
    }

    /** 드라이버가 남기는 원인 메시지에 깨진 인덱스 이름이 들어 있다. 이름을 모르면 제약을 구분할 수 없다. */
    private static boolean violatesNicknameUniqueness(DataIntegrityViolationException e) {
        String cause = e.getMostSpecificCause().getMessage();
        return cause != null && cause.contains(NICKNAME_UNIQUE_INDEX);
    }
}
