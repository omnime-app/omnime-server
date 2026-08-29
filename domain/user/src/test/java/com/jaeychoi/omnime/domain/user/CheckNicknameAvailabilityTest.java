package com.jaeychoi.omnime.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;

import org.junit.jupiter.api.Test;

class CheckNicknameAvailabilityTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final CheckNicknameAvailability checkAvailability = new CheckNicknameAvailability(users);

    @Test
    void reportsAFreeNameAsAvailable() {
        User mine = register("재영", "kakao-sub-1");

        NicknameAvailability availability = checkAvailability.check(mine.id(), "아무도안쓰는이름");

        assertThat(availability.available()).isTrue();
        assertThat(availability.nickname()).isEqualTo(Nickname.of("아무도안쓰는이름"));
    }

    @Test
    void reportsANameAnotherUserHasAsTaken() {
        register("재영", "kakao-sub-1");
        User mine = register("두번째", "kakao-sub-2");

        assertThat(checkAvailability.check(mine.id(), "재영").available()).isFalse();
        assertThat(checkAvailability.check(mine.id(), "JAEYONG").available()).isTrue();
    }

    @Test
    void reportsANameThatOnlyDiffersInCaseAsTaken() {
        register("Jaeyong", "kakao-sub-1");
        User mine = register("두번째", "kakao-sub-2");

        assertThat(checkAvailability.check(mine.id(), "jaeyong").available()).isFalse();
    }

    /** 안 바꾸는 것은 충돌이 아니므로 자기 이름은 언제나 쓸 수 있다고 답한다. */
    @Test
    void reportsYourOwnCurrentNameAsAvailable() {
        User mine = register("재영", "kakao-sub-1");

        assertThat(checkAvailability.check(mine.id(), "재영").available()).isTrue();
    }

    /** 답이 사용 가능/불가로 나뉘기 전에 애초에 닉네임이 될 수 없는 값은 거절한다. */
    @Test
    void rejectsAValueThatCannotBecomeANickname() {
        User mine = register("재영", "kakao-sub-1");

        assertThatThrownBy(() -> checkAvailability.check(mine.id(), "  ")).isInstanceOf(InvalidNicknameException.class);
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        users.register(
                user, SocialIdentity.of(user.id(), new VerifiedIdentity(SocialProvider.KAKAO, subject, null, false)));
        return user;
    }
}
