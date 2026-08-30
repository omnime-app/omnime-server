package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.text.Normalizer;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.usecase.SocialSignInTest;

class ChangeNicknameTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final ChangeNickname changeNickname = new ChangeNickname(users);

    @Test
    void changesTheStoredNickname() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity()));

        UserProfile updated = changeNickname.changeNickname(user.id(), "새이름");

        assertThat(updated.user().nickname()).isEqualTo(Nickname.of("새이름"));
        assertThat(updated.provider()).isEqualTo(SocialProvider.KAKAO);
        assertThat(users.findById(user.id())).contains(updated.user());
    }

    @Test
    void rejectsANicknameAnotherUserAlreadyHas() {
        register("재영", "kakao-sub-1");
        User mine = register("두번째", "kakao-sub-2");

        assertThatThrownBy(() -> changeNickname.changeNickname(mine.id(), "재영"))
                .isInstanceOf(NicknameAlreadyTakenException.class)
                .hasMessageContaining("재영");
    }

    /** 대소문자만 다른 이름은 화면에서 구별되지 않는다. 같은 이름으로 본다. */
    @Test
    void rejectsANicknameThatDiffersOnlyInCase() {
        register("Jaeyong", "kakao-sub-1");
        User mine = register("두번째", "kakao-sub-2");

        assertThatThrownBy(() -> changeNickname.changeNickname(mine.id(), "jaeYONG"))
                .isInstanceOf(NicknameAlreadyTakenException.class);
    }

    /** 조합형으로 친 한글은 바이트가 다르지만 눈에는 같다. NFC로 합친 뒤 비교한다. */
    @Test
    void rejectsANicknameThatDiffersOnlyInUnicodeNormalization() {
        register("재영", "kakao-sub-1");
        User mine = register("두번째", "kakao-sub-2");

        String decomposed = Normalizer.normalize("재영", Normalizer.Form.NFD);

        assertThat(decomposed).isNotEqualTo("재영");
        assertThatThrownBy(() -> changeNickname.changeNickname(mine.id(), decomposed))
                .isInstanceOf(NicknameAlreadyTakenException.class);
    }

    @Test
    void keepingYourOwnNicknameIsNotAConflict() {
        User mine = register("재영", "kakao-sub-1");

        UserProfile updated = changeNickname.changeNickname(mine.id(), "재영");

        assertThat(updated.user().nickname()).isEqualTo(Nickname.of("재영"));
    }

    /** 자기 이름의 대소문자만 고치는 것도 자기 이름이다. */
    @Test
    void changingOnlyTheCaseOfYourOwnNicknameSucceeds() {
        User mine = register("jaeyong", "kakao-sub-1");

        UserProfile updated = changeNickname.changeNickname(mine.id(), "Jaeyong");

        assertThat(updated.user().nickname()).isEqualTo(Nickname.of("Jaeyong"));
    }

    /** 앞뒤 공백과 중간의 연속 공백은 조용히 정리한다. 보이지 않는 차이로 거절하지 않는다. */
    @Test
    void trimsAndCollapsesWhitespaceBeforeStoring() {
        User mine = register("재영", "kakao-sub-1");

        UserProfile updated = changeNickname.changeNickname(mine.id(), "  김  재영  ");

        assertThat(updated.user().nickname()).isEqualTo(Nickname.of("김 재영"));
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> changeNickname.changeNickname(gone, "새이름"))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        users.register(user, SocialIdentity.of(user.id(), identity(subject)));
        return user;
    }

    private static VerifiedIdentity identity() {
        return identity("kakao-sub-1");
    }

    private static VerifiedIdentity identity(String subject) {
        return new VerifiedIdentity(SocialProvider.KAKAO, subject, "a@example.com", true);
    }
}
