package com.jaeychoi.omnime.domain.user.auth.usecase;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

/**
 * 테스트 전용 인메모리 구현. 실제 저장소에서 유니크 인덱스가 하는 일까지 흉내낸다 — 확인을 통과하고도
 * 저장이 막힐 수 있어야 닉네임 충돌과 소셜 재가입을 테스트가 증명할 수 있다.
 */
public final class InMemoryUsers implements UserRepository {

    private final Map<UUID, User> saved = new HashMap<>();
    private final Map<UUID, SocialIdentity> identities = new HashMap<>();

    /** 이미 가입해 있는 사용자와 함께 시작한다. 조회만 필요한 테스트가 준비를 한 줄로 끝내려고 쓴다. */
    public static InMemoryUsers with(User... existing) {
        InMemoryUsers users = new InMemoryUsers();
        for (User user : existing) {
            users.save(user);
        }
        return users;
    }

    /** 저장된 사용자. 무엇이 남았는지를 보는 테스트가 쓴다. */
    public List<User> saved() {
        return List.copyOf(saved.values());
    }

    /** 저장된 소셜 신원. */
    public List<SocialIdentity> identities() {
        return List.copyOf(identities.values());
    }

    @Override
    public Optional<User> findById(UUID userId) {
        return Optional.ofNullable(saved.get(userId));
    }

    @Override
    public Optional<User> findBySocial(SocialProvider provider, String subject) {
        return identities.values().stream()
                .filter(identity ->
                        identity.provider() == provider && identity.subject().equals(subject))
                .findFirst()
                .map(identity -> saved.get(identity.userId()));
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
        if (findBySocial(identity.provider(), identity.subject()).isPresent()) {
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
        saved.put(user.id(), user);
        return user;
    }

    @Override
    public void softDeleteById(UUID userId, Instant deletedAt) {
        saved.remove(userId);
        identities.values().removeIf(identity -> identity.userId().equals(userId));
    }
}
