package com.jaeychoi.omnime.domain.user.account;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 탈퇴 유예가 끝난 계정의 계정 정보를 지운다. 무엇을 지우고 무엇을 남기는지는
 * {@link WithdrawnUserAnonymizer}에 있다.
 *
 * <p><b>한 계정의 실패가 나머지를 막지 않는다.</b> 실패한 계정은 표시가 그대로라 다음 주기가 다시 집는다.
 */
@Slf4j
@RequiredArgsConstructor
public class AnonymizeWithdrawnUsers {

    private final UserRepository users;
    private final WithdrawnUserAnonymizer anonymizer;
    private final Duration withdrawalGracePeriod;
    private final Clock clock;

    /** 유예가 끝난 계정을 오래된 것부터 {@code batchSize}개까지 처리하고, 지운 계정 수를 돌려준다. */
    public int anonymizeDue(int batchSize) {
        Instant now = clock.instant();
        int anonymized = 0;
        for (UUID userId : users.findWithdrawnBefore(now.minus(withdrawalGracePeriod), batchSize)) {
            try {
                if (anonymizer.anonymize(userId, now)) {
                    anonymized++;
                }
            } catch (RuntimeException failure) {
                log.warn("withdrawn user was not anonymized: userId={} reason={}", userId, failure.toString());
            }
        }
        return anonymized;
    }
}
