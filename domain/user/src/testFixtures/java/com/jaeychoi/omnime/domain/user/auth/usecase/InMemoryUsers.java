package com.jaeychoi.omnime.domain.user.auth.usecase;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawnUser;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalFeedback;

/**
 * 테스트 전용 인메모리 구현. 실제 저장소에서 유니크 인덱스가 하는 일까지 흉내낸다 — 확인을 통과하고도
 * 저장이 막힐 수 있어야 닉네임 충돌과 소셜 재가입을 테스트가 증명할 수 있다.
 *
 * <p>탈퇴도 실제와 같게 흉내낸다. 행과 소셜 신원이 남아 유예 동안 같은 소셜 계정의 가입을 막고, 닉네임도
 * 그대로 묶여 있다.
 */
public final class InMemoryUsers implements UserRepository {

    private int saveCount;

    private final Map<UUID, User> saved = new HashMap<>();
    private final Map<UUID, SocialIdentity> identities = new HashMap<>();
    private final Map<UUID, Instant> withdrawnAt = new HashMap<>();
    private final Set<UUID> anonymized = new HashSet<>();
    private final List<FeedbackRow> feedbacks = new ArrayList<>();

    /** 남은 탈퇴 사유 줄. 실제 표처럼 탈퇴 한 번이 한 줄이고, 복구하면 그 줄에 시각이 적힌다. */
    public record FeedbackRow(UUID userId, WithdrawalFeedback feedback, Instant withdrawnAt, Instant restoredAt) {}

    /** 남은 탈퇴 사유 줄, 남긴 차례대로. */
    public List<FeedbackRow> feedbacks() {
        return List.copyOf(feedbacks);
    }

    /** 이미 가입해 있는 사용자와 함께 시작한다. 조회만 필요한 테스트가 준비를 한 줄로 끝내려고 쓴다. */
    public static InMemoryUsers with(User... existing) {
        InMemoryUsers users = new InMemoryUsers();
        for (User user : existing) {
            users.save(user);
        }
        return users;
    }

    /** 살아 있는 사용자. 무엇이 남았는지를 보는 테스트가 쓴다. */
    public List<User> saved() {
        return saved.values().stream()
                .filter(user -> !withdrawnAt.containsKey(user.id()))
                .toList();
    }

    /** 저장된 소셜 신원. */
    public List<SocialIdentity> identities() {
        return List.copyOf(identities.values());
    }

    /** 이 계정을 익명화된 것으로 표시한다. 익명화 뒤의 동작을 보는 테스트가 쓴다. */
    public void markAnonymized(UUID userId) {
        anonymized.add(userId);
        identities.values().removeIf(identity -> identity.userId().equals(userId));
    }

    @Override
    public Optional<User> findById(UUID userId) {
        return Optional.ofNullable(saved.get(userId)).filter(user -> !withdrawnAt.containsKey(user.id()));
    }

    @Override
    public Optional<User> findBySocial(SocialProvider provider, String subject) {
        return identityOf(provider, subject).flatMap(identity -> findById(identity.userId()));
    }

    @Override
    public Optional<WithdrawnUser> findWithdrawnBySocial(SocialProvider provider, String subject) {
        return identityOf(provider, subject).flatMap(identity -> findWithdrawnById(identity.userId()));
    }

    @Override
    public Optional<WithdrawnUser> findWithdrawnById(UUID userId) {
        if (!withdrawnAt.containsKey(userId) || anonymized.contains(userId)) {
            return Optional.empty();
        }
        return Optional.of(new WithdrawnUser(saved.get(userId), withdrawnAt.get(userId)));
    }

    @Override
    public Map<UUID, UUID> profilePhotosOf(Collection<UUID> userIds) {
        Map<UUID, UUID> photos = new HashMap<>();
        for (UUID userId : userIds) {
            findById(userId)
                    .filter(user -> user.profilePhotoAssetId() != null)
                    .ifPresent(user -> photos.put(userId, user.profilePhotoAssetId()));
        }
        return photos;
    }

    @Override
    public boolean existsOtherUserWithNickname(Nickname nickname, UUID userId) {
        return saved.values().stream()
                .anyMatch(user ->
                        !user.id().equals(userId) && user.nickname().key().equals(nickname.key()));
    }

    @Override
    public Optional<SocialIdentity> findIdentityByUserId(UUID userId) {
        return identities.values().stream()
                .filter(identity -> identity.userId().equals(userId))
                .findFirst();
    }

    @Override
    public User register(User user, SocialIdentity identity) {
        // 실제 저장소에서는 (provider, subject) 유니크 인덱스가 하는 일이다. 탈퇴 유예 중인 신원도 막는다.
        if (identityOf(identity.provider(), identity.subject()).isPresent()) {
            throw new SocialIdentityAlreadyRegisteredException(identity.provider());
        }
        // 실제 저장소에서는 유니크 인덱스가 하는 일이다. 확인을 통과하고도 저장이 막힐 수 있어야 한다.
        if (existsOtherUserWithNickname(user.nickname(), user.id())) {
            throw new NicknameAlreadyTakenException(user.nickname());
        }
        saved.put(user.id(), user);
        identities.put(identity.id(), identity);
        return user;
    }

    @Override
    public User save(User user) {
        if (existsOtherUserWithNickname(user.nickname(), user.id())) {
            throw new NicknameAlreadyTakenException(user.nickname());
        }
        saveCount++;
        saved.put(user.id(), user);
        return user;
    }

    /** 쓰기가 실제로 일어났는지 보는 시험이 있다("같은 값이면 쓰지 않는다"). */
    public int saveCount() {
        return saveCount;
    }

    @Override
    public void softDeleteById(UUID userId, Instant deletedAt) {
        if (saved.containsKey(userId)) {
            withdrawnAt.putIfAbsent(userId, deletedAt);
        }
    }

    @Override
    public void softDeleteById(UUID userId, Instant deletedAt, WithdrawalFeedback feedback) {
        if (saved.containsKey(userId) && !withdrawnAt.containsKey(userId)) {
            withdrawnAt.put(userId, deletedAt);
            feedbacks.add(new FeedbackRow(userId, feedback, deletedAt, null));
        }
    }

    @Override
    public boolean restore(UUID userId, Instant restoredAt) {
        if (!withdrawnAt.containsKey(userId) || anonymized.contains(userId)) {
            return false;
        }
        withdrawnAt.remove(userId);
        for (int i = feedbacks.size() - 1; i >= 0; i--) {
            FeedbackRow row = feedbacks.get(i);
            if (userId.equals(row.userId()) && row.restoredAt() == null) {
                feedbacks.set(i, new FeedbackRow(userId, row.feedback(), row.withdrawnAt(), restoredAt));
                break;
            }
        }
        return true;
    }

    @Override
    public void releaseIdentity(UUID userId) {
        identities.values().removeIf(identity -> identity.userId().equals(userId));
    }

    @Override
    public List<UUID> findWithdrawnBefore(Instant cutoff, int limit) {
        return withdrawnAt.entrySet().stream()
                .filter(entry -> entry.getValue().isBefore(cutoff) && !anonymized.contains(entry.getKey()))
                .sorted(Map.Entry.comparingByValue())
                .limit(limit)
                .map(Map.Entry::getKey)
                .toList();
    }

    @Override
    public List<UUID> findAllWithdrawnBefore(Instant cutoff, int limit) {
        return withdrawnAt.entrySet().stream()
                .filter(entry -> entry.getValue().isBefore(cutoff))
                .sorted(Map.Entry.comparingByValue())
                .limit(limit)
                .map(Map.Entry::getKey)
                .toList();
    }

    /** 계정을 흔적 없이 지운 것으로 만든다. 보관 기간이 끝난 뒤의 동작을 보는 테스트가 쓴다. */
    public void markPurged(UUID userId) {
        saved.remove(userId);
        withdrawnAt.remove(userId);
        anonymized.remove(userId);
        identities.values().removeIf(identity -> identity.userId().equals(userId));
    }

    private Optional<SocialIdentity> identityOf(SocialProvider provider, String subject) {
        return identities.values().stream()
                .filter(identity ->
                        identity.provider() == provider && identity.subject().equals(subject))
                .findFirst();
    }
}
