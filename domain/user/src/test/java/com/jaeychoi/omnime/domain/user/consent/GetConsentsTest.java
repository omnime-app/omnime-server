package com.jaeychoi.omnime.domain.user.consent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.auth.usecase.SocialSignInTest;

class GetConsentsTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final InMemoryUserConsents consents = new InMemoryUserConsents();
    private final GetConsents getConsents = new GetConsents(users, consents);

    @Test
    void returnsOnlyTheLatestRowPerTypeAfterMultipleAppends() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        consents.saveAll(List.of(
                new UserConsent(user.id(), ConsentType.MARKETING, false, null, Instant.parse("2026-01-01T00:00:00Z"))));
        consents.saveAll(List.of(
                new UserConsent(user.id(), ConsentType.MARKETING, true, null, Instant.parse("2026-02-01T00:00:00Z"))));

        List<UserConsent> latest = getConsents.latestFor(user.id());

        assertThat(latest).hasSize(1);
        assertThat(latest.get(0).agreed()).isTrue();
        assertThat(latest.get(0).agreedAt()).isEqualTo(Instant.parse("2026-02-01T00:00:00Z"));
    }

    @Test
    void returnsAnEmptyListWhenNoConsentHasEverBeenRecorded() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        assertThat(getConsents.latestFor(user.id())).isEmpty();
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> getConsents.latestFor(gone))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
    }
}
