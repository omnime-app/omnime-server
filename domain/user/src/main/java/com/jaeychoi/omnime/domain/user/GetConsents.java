package com.jaeychoi.omnime.domain.user;

import java.util.List;
import java.util.UUID;

/** 타입별 가장 최근 동의 상태를 조회한다. */
public class GetConsents {

    private final UserRepository users;
    private final UserConsentRepository consents;

    public GetConsents(UserRepository users, UserConsentRepository consents) {
        this.users = users;
        this.consents = consents;
    }

    public List<UserConsent> latestFor(UUID userId) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        return consents.findLatestByUserId(userId);
    }
}
