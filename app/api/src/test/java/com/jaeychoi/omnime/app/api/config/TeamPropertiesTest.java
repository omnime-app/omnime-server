package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** 초대 코드 열쇠가 없으면 평문으로 물러나지 않고 기동에서 멈춘다. 열쇠는 어디에도 찍히지 않는다. */
class TeamPropertiesTest {

    private static final String KEY = "b21uaW1lLXRlc3QtdGVhbS1pbnZpdGUtY29kZS1rZXkh";

    @Test
    void refusesToStartWithoutAUsableInviteCodeSecret() {
        assertThatThrownBy(() -> properties("").inviteCodeDigest())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OMNIME_TEAM_INVITE_CODE_SECRET");
        assertThatThrownBy(() -> properties("not base64!").inviteCodeDigest())
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> properties("c2hvcnQ=").inviteCodeDigest())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void buildsTheDigestAndTheInviteUrlWithoutPrintingTheSecret() {
        TeamProperties team = properties(KEY);

        assertThat(team.inviteCodeDigest()).isNotNull();
        assertThat(team.urlOf("abc")).isEqualTo("https://omnime.p-e.kr/t/abc");
        assertThat(team.toString()).doesNotContain(KEY);
    }

    private static TeamProperties properties(String secret) {
        return new TeamProperties(new TeamProperties.Invite("https://omnime.p-e.kr/t/", secret), null, null, null);
    }
}
