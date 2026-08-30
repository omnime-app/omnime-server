package com.jaeychoi.omnime.domain.user.consent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** {@link RecordConsentsTest}와 {@link GetConsentsTest}가 함께 쓰는 인메모리 더블. append 전용이라
 * 저장은 계속 쌓이고, 최신 조회는 타입별 마지막 저장분만 남긴다. */
final class InMemoryUserConsents implements UserConsentRepository {

    final List<UserConsent> saved = new ArrayList<>();

    @Override
    public List<UserConsent> saveAll(List<UserConsent> consents) {
        saved.addAll(consents);
        return List.copyOf(consents);
    }

    @Override
    public List<UserConsent> findLatestByUserId(UUID userId) {
        Map<ConsentType, UserConsent> latestByType = new LinkedHashMap<>();
        for (UserConsent consent : saved) {
            if (consent.userId().equals(userId)) {
                latestByType.put(consent.type(), consent);
            }
        }
        return List.copyOf(latestByType.values());
    }
}
