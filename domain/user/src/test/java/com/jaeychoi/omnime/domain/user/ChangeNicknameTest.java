package com.jaeychoi.omnime.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ChangeNicknameTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final ChangeNickname changeNickname = new ChangeNickname(users);

    @Test
    void changesTheStoredNickname() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));

        UserProfile updated = changeNickname.changeNickname(user.id(), "새이름");

        assertThat(updated.user().nickname()).isEqualTo("새이름");
        assertThat(updated.provider()).isEqualTo(SocialProvider.KAKAO);
        assertThat(users.findById(user.id())).contains(updated.user());
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> changeNickname.changeNickname(gone, "새이름"))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
    }

    private static VerifiedIdentity identity() {
        return new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-1", "a@example.com", true);
    }
}
