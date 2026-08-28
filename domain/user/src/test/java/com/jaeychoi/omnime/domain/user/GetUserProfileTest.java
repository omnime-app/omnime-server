package com.jaeychoi.omnime.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class GetUserProfileTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final GetUserProfile getUserProfile = new GetUserProfile(users);

    @Test
    void returnsTheStoredProfile() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));

        assertThat(getUserProfile.byId(user.id())).isEqualTo(user);
    }

    @Test
    void failsWhenTheTokenPointsAtAUserThatNoLongerExists() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> getUserProfile.byId(gone))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());

        assertThat(users.findById(gone)).isEqualTo(Optional.empty());
    }

    private static VerifiedIdentity identity() {
        return new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-1", "a@example.com", true);
    }
}
