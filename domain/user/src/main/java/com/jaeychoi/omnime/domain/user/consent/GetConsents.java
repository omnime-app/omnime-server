package com.jaeychoi.omnime.domain.user.consent;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.account.UserRepository;

import lombok.RequiredArgsConstructor;

/** 타입별 가장 최근 동의 상태를 조회한다. */
@RequiredArgsConstructor
public class GetConsents {

    private final UserRepository users;
    private final UserConsentRepository consents;

    public List<UserConsent> latestFor(UUID userId) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        return consents.findLatestByUserId(userId);
    }
}
