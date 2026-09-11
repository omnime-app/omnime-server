package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

class PurgeWithdrawnUsersTest {

    private static final Instant NOW = Instant.parse("2029-03-01T00:00:00Z");
    private static final Period RETENTION = Period.ofYears(3);
    /** 달력으로 3년 전. 사이에 2028년 2월 29일이 끼어 있어 1095일 전보다 하루 이르다. */
    private static final Instant CUTOFF = Instant.parse("2026-03-01T00:00:00Z");

    private final InMemoryUsers users = new InMemoryUsers();
    private final List<String> steps = new ArrayList<>();
    private Set<UUID> filesFailing = Set.of();

    private final WithdrawnUserFiles files = userId -> {
        if (filesFailing.contains(userId)) {
            throw new IllegalStateException("storage is down");
        }
        steps.add("files:" + userId);
    };
    private final WithdrawnUserPurger purger = (userId, withdrawnBefore) -> {
        steps.add("rows:" + userId);
        users.markPurged(userId);
        return true;
    };
    private final PurgeWithdrawnUsers purgeWithdrawnUsers =
            new PurgeWithdrawnUsers(users, files, purger, RETENTION, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void purgesOnlyAccountsWhoseRetentionIsOver() {
        UUID expired = withdraw("오래전", CUTOFF.minus(Duration.ofDays(1)));
        withdraw("최근", CUTOFF.plus(Duration.ofDays(1)));

        int count = purgeWithdrawnUsers.purgeDue(10);

        assertThat(count).isEqualTo(1);
        assertThat(steps).containsExactly("files:" + expired, "rows:" + expired);
    }

    /** 3년을 1095일로 세면 윤년이 낀 기간에 하루 일찍 지운다. 보관 기간은 달력으로 센다. */
    @Test
    void countsTheRetentionInCalendarYears() {
        withdraw("윤년", NOW.minus(Duration.ofDays(1095)));

        assertThat(purgeWithdrawnUsers.purgeDue(10)).isZero();
        assertThat(steps).isEmpty();
    }

    /** 익명화는 계정 정보만 지운다. 보관 기간이 끝나면 익명화된 계정도 남김없이 지운다. */
    @Test
    void purgesAnonymizedAccountsToo() {
        UUID anonymized = withdraw("익명화됨", CUTOFF.minus(Duration.ofDays(1)));
        users.markAnonymized(anonymized);

        assertThat(purgeWithdrawnUsers.purgeDue(10)).isEqualTo(1);
        assertThat(steps).containsExactly("files:" + anonymized, "rows:" + anonymized);
    }

    /**
     * 파일을 못 지운 계정은 행도 지우지 않는다. 행이 먼저 사라지면 어느 파일이 그 계정의 것인지 다시 찾을
     * 수 없다. 다른 계정은 계속 지운다.
     */
    @Test
    void keepsTheRowsWhenTheFilesCouldNotBeDeleted() {
        UUID broken = withdraw("먼저", CUTOFF.minus(Duration.ofDays(3)));
        UUID healthy = withdraw("나중", CUTOFF.minus(Duration.ofDays(2)));
        filesFailing = Set.of(broken);

        int count = purgeWithdrawnUsers.purgeDue(10);

        assertThat(count).isEqualTo(1);
        assertThat(steps).containsExactly("files:" + healthy, "rows:" + healthy);
        assertThat(users.findAllWithdrawnBefore(CUTOFF, 10)).containsExactly(broken);
    }

    @Test
    void takesTheOldestAccountsFirstUpToTheBatchSize() {
        UUID oldest = withdraw("첫째", CUTOFF.minus(Duration.ofDays(3)));
        UUID middle = withdraw("둘째", CUTOFF.minus(Duration.ofDays(2)));
        withdraw("셋째", CUTOFF.minus(Duration.ofDays(1)));

        int count = purgeWithdrawnUsers.purgeDue(2);

        assertThat(count).isEqualTo(2);
        assertThat(steps).containsExactly("files:" + oldest, "rows:" + oldest, "files:" + middle, "rows:" + middle);
    }

    private UUID withdraw(String nickname, Instant withdrawnAt) {
        User user = users.save(User.create(nickname, ZoneId.of("Asia/Seoul")));
        users.softDeleteById(user.id(), withdrawnAt);
        return user.id();
    }
}
