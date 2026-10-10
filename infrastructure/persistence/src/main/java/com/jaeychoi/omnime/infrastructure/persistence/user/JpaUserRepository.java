package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawnUser;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalFeedback;
import com.jaeychoi.omnime.support.common.UuidV7;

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
    public Optional<WithdrawnUser> findWithdrawnBySocial(SocialProvider provider, String subject) {
        return identities
                .findByProviderAndSubject(provider, subject)
                .flatMap(identity -> findWithdrawnById(identity.userId()));
    }

    @Override
    public Optional<WithdrawnUser> findWithdrawnById(UUID userId) {
        return users.findByIdAndDeletedAtIsNotNullAndAnonymizedAtIsNull(userId)
                .map(entity -> new WithdrawnUser(entity.toDomain(), entity.deletedAt()));
    }

    @Override
    public Map<UUID, UUID> profilePhotosOf(Collection<UUID> userIds) {
        Map<UUID, UUID> photos = new HashMap<>();
        if (userIds.isEmpty()) {
            return photos;
        }
        for (Object[] row : users.findLiveProfilePhotos(userIds)) {
            photos.put((UUID) row[0], (UUID) row[1]);
        }
        return photos;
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
                // (provider, subject) 유니크 제약. 가입 요청이 동시에 두 번 들어왔거나, 이 소셜 계정이
                // 탈퇴 유예 중이다.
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
     * <b>행을 지우지 않고 닉네임·소셜 신원도 그대로 둔다.</b> 유예 동안 그 소셜 계정으로 새로 가입하지
     * 못하게 막고, 복구할 때 되돌릴 것이 없게 한다. 자리는 유예가 끝난 뒤 익명화가 비운다.
     */
    @Override
    public void softDeleteById(UUID userId, Instant deletedAt) {
        transactionTemplate.executeWithoutResult(
                status -> users.softDelete(userId, deletedAt.atOffset(ZoneOffset.UTC)));
    }

    /** 표시가 실제로 남았을 때만(이미 탈퇴한 행이 아닐 때만) 사유를 남긴다. 둘은 함께 커밋되거나 함께 롤백된다. */
    @Override
    public void softDeleteById(UUID userId, Instant deletedAt, WithdrawalFeedback feedback) {
        OffsetDateTime at = deletedAt.atOffset(ZoneOffset.UTC);
        transactionTemplate.executeWithoutResult(status -> {
            if (users.softDelete(userId, at) > 0) {
                users.insertWithdrawalFeedback(
                        UuidV7.generate(), userId, feedback.reason().name(), feedback.detail(), at);
            }
        });
    }

    @Override
    public boolean restore(UUID userId, Instant restoredAt) {
        Integer restored = transactionTemplate.execute(status -> {
            int count = users.restore(userId);
            if (count > 0) {
                users.markWithdrawalFeedbackRestored(userId, restoredAt.atOffset(ZoneOffset.UTC));
            }
            return count;
        });
        return restored != null && restored > 0;
    }

    /**
     * 소셜 신원에 접두어를 붙여 {@code (provider, subject)} 유니크를 풀어 준다. 행은 익명화가 지운다 —
     * 여기서는 같은 소셜 계정의 새 가입을 막지 않는 것만 한다.
     */
    @Override
    public void releaseIdentity(UUID userId) {
        transactionTemplate.executeWithoutResult(status -> identities.detachWithdrawn(userId, withdrawalPrefix()));
    }

    @Override
    public List<UUID> findWithdrawnBefore(Instant cutoff, int limit) {
        return users.findWithdrawnBefore(cutoff.atOffset(ZoneOffset.UTC), limit);
    }

    @Override
    public List<UUID> findAllWithdrawnBefore(Instant cutoff, int limit) {
        return users.findAllWithdrawnBefore(cutoff.atOffset(ZoneOffset.UTC), limit);
    }

    /** {@code delete-<uuid 앞 8자리>-}. 풀어 준 신원끼리 부딪히지 않도록 건마다 다르다. */
    private static String withdrawalPrefix() {
        return "delete-" + UUID.randomUUID().toString().substring(0, 8) + "-";
    }

    /** 드라이버가 남기는 원인 메시지에 깨진 인덱스 이름이 들어 있다. 이름을 모르면 제약을 구분할 수 없다. */
    private static boolean violatesNicknameUniqueness(DataIntegrityViolationException e) {
        String cause = e.getMostSpecificCause().getMessage();
        return cause != null && cause.contains(NICKNAME_UNIQUE_INDEX);
    }
}
