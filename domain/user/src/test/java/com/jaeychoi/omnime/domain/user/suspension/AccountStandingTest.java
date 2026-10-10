package com.jaeychoi.omnime.domain.user.suspension;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.suspension.AccountStanding.Standing;

class AccountStandingTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");

    private final User member = User.create("하늘", ZoneId.of("Asia/Seoul"));
    private final InMemoryUsers users = InMemoryUsers.with(member);
    private final Map<UUID, UserSuspension> suspended = new HashMap<>();
    private final AccountStanding standing = new AccountStanding(
            users, userId -> Optional.ofNullable(suspended.get(userId)), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aLiveAccountWithoutSuspensionIsActive() {
        assertThat(standing.of(member.id()).active()).isTrue();
    }

    @Test
    void anUnknownOrWithdrawnAccountIsGone() {
        assertThat(standing.of(UUID.randomUUID())).isInstanceOf(Standing.Gone.class);
    }

    @Test
    void aSuspensionBlocksUntilItsEnd() {
        Instant until = NOW.plusSeconds(3600);
        suspended.put(member.id(), new UserSuspension(NOW.minusSeconds(60), until, "욕설"));

        assertThat(standing.of(member.id())).isEqualTo(new Standing.Suspended(Optional.of(until)));
    }

    @Test
    void anIndefiniteSuspensionHasNoEnd() {
        suspended.put(member.id(), new UserSuspension(NOW.minusSeconds(60), null, "사칭"));

        assertThat(standing.of(member.id())).isEqualTo(new Standing.Suspended(Optional.empty()));
    }

    /** 풀리는 때가 지나면 운영자가 따로 풀지 않아도 막지 않는다. */
    @Test
    void anExpiredSuspensionNoLongerBlocks() {
        suspended.put(member.id(), new UserSuspension(NOW.minusSeconds(7200), NOW, "스팸"));

        assertThat(standing.of(member.id()).active()).isTrue();
    }

    /** 끝나기 직전까지는 막고, 끝나는 순간부터는 막지 않는다. */
    @Test
    void theEndIsExclusiveToTheMillisecond() {
        suspended.put(member.id(), new UserSuspension(NOW.minusSeconds(7200), NOW.plusMillis(1), "스팸"));

        assertThat(standing.of(member.id())).isInstanceOf(Standing.Suspended.class);
    }
}
