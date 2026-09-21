package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 시간대는 AI가 "내일 3시"를 푸는 기준 달력이다. 가입할 때 한 번 받고 끝이면 출장 중에 가입한 사람은
 * 돌아와서도 그 나라 달력으로 일정이 잡힌다.
 */
class ChangeUserTimezoneTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final ChangeUserTimezone changeTimezone = new ChangeUserTimezone(users);

    @Test
    void 시간대를_바꾸면_그_값이_남는다() {
        User me = register("재영", ZoneId.of("America/New_York"));

        UserProfile changed = changeTimezone.changeTimezone(me.id(), "Asia/Seoul");

        assertThat(changed.user().timezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(users.findById(me.id()).orElseThrow().timezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
    }

    /** 앱이 앞으로 나올 때마다 보내므로 대부분의 호출이 같은 값이다. 그때마다 쓰면 쓰기가 헛돈다. */
    @Test
    void 같은_시간대를_다시_보내면_쓰지_않는다() {
        User me = register("재영", ZoneId.of("Asia/Seoul"));
        int writesBefore = users.saveCount();

        UserProfile unchanged = changeTimezone.changeTimezone(me.id(), "Asia/Seoul");

        assertThat(unchanged.user().timezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(users.saveCount()).isEqualTo(writesBefore);
    }

    @Test
    void 알_수_없는_시간대는_거절한다() {
        User me = register("재영", ZoneId.of("Asia/Seoul"));

        assertThatThrownBy(() -> changeTimezone.changeTimezone(me.id(), "Asia/Seoul_Typo"))
                .isInstanceOf(UnknownTimezoneException.class);
        assertThatThrownBy(() -> changeTimezone.changeTimezone(me.id(), " "))
                .isInstanceOf(UnknownTimezoneException.class);
    }

    @Test
    void 없는_사용자는_찾을_수_없다() {
        assertThatThrownBy(() -> changeTimezone.changeTimezone(UUID.randomUUID(), "Asia/Seoul"))
                .isInstanceOf(UserNotFoundException.class);
    }

    private User register(String nickname, ZoneId timezone) {
        User user = User.create(nickname, timezone);
        SocialIdentity identity =
                new SocialIdentity(UUID.randomUUID(), user.id(), SocialProvider.KAKAO, "sub-" + nickname, null);
        return users.register(user, identity);
    }
}
