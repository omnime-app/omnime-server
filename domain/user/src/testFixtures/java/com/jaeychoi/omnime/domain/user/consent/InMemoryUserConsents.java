package com.jaeychoi.omnime.domain.user.consent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 동의 이력을 쌓아 두는 인메모리 대역. append 전용이라 저장은 계속 쌓이고, 최신 조회는 타입별 마지막
 * 저장분만 남긴다 — 실제 어댑터가 지켜야 할 계약이 그것이다.
 */
public final class InMemoryUserConsents implements UserConsentRepository {

    public final List<UserConsent> saved = new ArrayList<>();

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
