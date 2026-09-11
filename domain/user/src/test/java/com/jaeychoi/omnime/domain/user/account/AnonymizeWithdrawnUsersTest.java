package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

class AnonymizeWithdrawnUsersTest {

    private static final Instant NOW = Instant.parse("2026-03-01T00:00:00Z");
    private static final Duration GRACE = Duration.ofDays(30);

    private final InMemoryUsers users = new InMemoryUsers();
    private final List<UUID> anonymized = new ArrayList<>();
    private Set<UUID> failing = Set.of();

    private final WithdrawnUserAnonymizer anonymizer = (userId, at) -> {
        if (failing.contains(userId)) {
            throw new IllegalStateException("database is down");
        }
        anonymized.add(userId);
        users.markAnonymized(userId);
        return true;
    };
    private final AnonymizeWithdrawnUsers anonymizeWithdrawnUsers =
            new AnonymizeWithdrawnUsers(users, anonymizer, GRACE, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void anonymizesOnlyAccountsWhoseGracePeriodIsOver() {
        UUID expired = withdraw("오래전", NOW.minus(GRACE).minus(Duration.ofDays(1)));
        withdraw("최근", NOW.minus(Duration.ofDays(5)));

        int count = anonymizeWithdrawnUsers.anonymizeDue(10);

        assertThat(count).isEqualTo(1);
        assertThat(anonymized).containsExactly(expired);
    }

    @Test
    void doesNotAnonymizeTheSameAccountTwice() {
        withdraw("오래전", NOW.minus(GRACE).minus(Duration.ofDays(1)));
        anonymizeWithdrawnUsers.anonymizeDue(10);

        int second = anonymizeWithdrawnUsers.anonymizeDue(10);

        assertThat(second).isZero();
        assertThat(anonymized).hasSize(1);
    }

    /** 한 계정이 실패해도 나머지는 지운다. 실패한 계정은 표시가 그대로라 다음 회차가 다시 집는다. */
    @Test
    void keepsGoingWhenOneAccountFails() {
        UUID broken = withdraw("먼저", NOW.minus(GRACE).minus(Duration.ofDays(3)));
        UUID healthy = withdraw("나중", NOW.minus(GRACE).minus(Duration.ofDays(2)));
        failing = Set.of(broken);

        int count = anonymizeWithdrawnUsers.anonymizeDue(10);

        assertThat(count).isEqualTo(1);
        assertThat(anonymized).containsExactly(healthy);
        assertThat(users.findWithdrawnBefore(NOW, 10)).containsExactly(broken);
    }

    @Test
    void takesTheOldestAccountsFirstUpToTheBatchSize() {
        UUID oldest = withdraw("첫째", NOW.minus(GRACE).minus(Duration.ofDays(3)));
        UUID middle = withdraw("둘째", NOW.minus(GRACE).minus(Duration.ofDays(2)));
        withdraw("셋째", NOW.minus(GRACE).minus(Duration.ofDays(1)));

        int count = anonymizeWithdrawnUsers.anonymizeDue(2);

        assertThat(count).isEqualTo(2);
        assertThat(anonymized).containsExactly(oldest, middle);
    }

    private UUID withdraw(String nickname, Instant withdrawnAt) {
        User user = users.save(User.create(nickname, ZoneId.of("Asia/Seoul")));
        users.softDeleteById(user.id(), withdrawnAt);
        return user.id();
    }
}
