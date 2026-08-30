package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.usecase.SocialSignInTest;

class GetUserProfileTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final GetUserProfile getUserProfile = new GetUserProfile(users);

    @Test
    void returnsTheStoredProfileWithTheLinkedSocialAccount() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));

        UserProfile profile = getUserProfile.byId(user.id());

        assertThat(profile.user()).isEqualTo(user);
        assertThat(profile.provider()).isEqualTo(SocialProvider.KAKAO);
        assertThat(profile.email()).isEqualTo("a@example.com");
    }

    @Test
    void leavesTheEmailEmptyWhenTheProviderDidNotGiveOne() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(
                user,
                SocialIdentity.of(user.id(), new VerifiedIdentity(SocialProvider.APPLE, "apple-sub-1", null, false)));

        assertThat(getUserProfile.byId(user.id()).email()).isNull();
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
