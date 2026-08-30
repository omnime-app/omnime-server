package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.consent.ConsentType;
import com.jaeychoi.omnime.domain.user.consent.UserConsent;
import com.jaeychoi.omnime.domain.user.consent.UserConsentRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaUserConsentRepository implements UserConsentRepository {

    private final UserConsentJpaRepository userConsents;

    @Override
    public List<UserConsent> saveAll(List<UserConsent> consents) {
        List<UserConsentEntity> entities =
                consents.stream().map(UserConsentEntity::from).toList();
        return userConsents.saveAll(entities).stream()
                .map(UserConsentEntity::toDomain)
                .toList();
    }

    @Override
    public List<UserConsent> findLatestByUserId(UUID userId) {
        // 타입, 최신순으로 정렬돼 오므로 타입마다 처음 등장하는 행만 남기면 된다.
        Map<ConsentType, UserConsent> latestByType = new LinkedHashMap<>();
        for (UserConsentEntity entity : userConsents.findByUserIdOrderByTypeAndAgreedAtDesc(userId)) {
            UserConsent consent = entity.toDomain();
            latestByType.putIfAbsent(consent.type(), consent);
        }
        return List.copyOf(latestByType.values());
    }
}
