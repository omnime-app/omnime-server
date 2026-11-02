package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 후보와 동의를 함께 심는 대역. 접수·받는 사람 수 시험이 같은 사람들을 쓴다.
 *
 * <p>후보 목록은 동의와 무관하게 돌려준다 — 동의 판정이 정책({@link MarketingConsent}) 한 곳에서만 일어나는지를
 * 보려면 저장소가 미리 걸러 주면 안 된다.
 */
final class MarketingAudienceFixture implements MarketingAudienceRepository, MarketingConsent {

    private final List<Candidate> real = new ArrayList<>();
    private final List<Candidate> test = new ArrayList<>();
    private final Set<UUID> consenting = new HashSet<>();

    UUID consentingUser(String timezone) {
        UUID id = add(real, timezone);
        consenting.add(id);
        return id;
    }

    UUID nonConsentingUser() {
        return add(real, "Asia/Seoul");
    }

    UUID consentingTestAccount() {
        UUID id = add(test, "Asia/Seoul");
        consenting.add(id);
        return id;
    }

    UUID nonConsentingTestAccount() {
        return add(test, "Asia/Seoul");
    }

    /** 동의한 사람인데 앱 버전과 마지막 사용일이 정해진 사람. 둘 다 {@code null}이면 모르는 것이다. */
    UUID consentingUser(String appVersion, LocalDate lastActiveDay) {
        UUID id = UUID.randomUUID();
        real.add(new Candidate(id, "Asia/Seoul", appVersion, lastActiveDay));
        consenting.add(id);
        return id;
    }

    void withdrawConsent(UUID userId) {
        consenting.remove(userId);
    }

    @Override
    public List<Candidate> candidates(boolean testAccounts) {
        return List.copyOf(testAccounts ? test : real);
    }

    @Override
    public boolean consents(UUID userId) {
        return consenting.contains(userId);
    }

    private static UUID add(List<Candidate> into, String timezone) {
        UUID id = UUID.randomUUID();
        into.add(new Candidate(id, timezone, null, null));
        return id;
    }
}
