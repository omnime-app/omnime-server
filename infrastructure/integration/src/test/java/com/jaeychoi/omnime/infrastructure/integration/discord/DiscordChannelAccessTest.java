package com.jaeychoi.omnime.infrastructure.integration.discord;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 문서의 권한 계산(compute_base_permissions → compute_overwrites)을 {@code VIEW_CHANNEL} 하나로 옮긴 것을 고정한다.
 * 비트는 VIEW_CHANNEL = 1024, ADMINISTRATOR = 8.
 */
class DiscordChannelAccessTest {

    private static final String GUILD = "guild-1";
    private static final String USER = "user-1";
    private static final String VIEW = "1024";

    @Test
    void letsAnyoneSeeAChannelWhenEveryoneMaySeeItAndNothingOverridesThat() {
        assertThat(access(List.of(), guild(VIEW), channel()).canView()).isTrue();
    }

    @Test
    void hidesAChannelWhoseEveryoneOverwriteDeniesViewing() {
        assertThat(access(List.of(), guild(VIEW), channel(overwrite(GUILD, 0, "0", VIEW)))
                        .canView())
                .isFalse();
    }

    /** 역할 덮어쓰기는 @everyone 덮어쓰기 뒤에 온다 — 비공개 채널에 역할로 들인 사람은 본다. */
    @Test
    void letsARoleOverwriteOpenAChannelHiddenFromEveryone() {
        assertThat(access(
                                List.of("role-1"),
                                guild(VIEW),
                                channel(overwrite(GUILD, 0, "0", VIEW), overwrite("role-1", 0, VIEW, "0")))
                        .canView())
                .isTrue();
    }

    /** 사람 덮어쓰기가 마지막이다. 역할로 열렸어도 그 사람만 막으면 못 본다. */
    @Test
    void letsAMemberOverwriteCloseAChannelTheirRoleOpened() {
        assertThat(access(
                                List.of("role-1"),
                                guild("0"),
                                channel(overwrite("role-1", 0, VIEW, "0"), overwrite(USER, 1, "0", VIEW)))
                        .canView())
                .isFalse();
    }

    @Test
    void letsAnAdministratorSeeEverything() {
        DiscordChannelAccess.Guild guild = new DiscordChannelAccess.Guild(
                GUILD,
                "someone-else",
                List.of(new DiscordChannelAccess.Role(GUILD, "0"), new DiscordChannelAccess.Role("admin", "8")));

        assertThat(access(List.of("admin"), guild, channel(overwrite(USER, 1, "0", VIEW)))
                        .canView())
                .isTrue();
    }

    @Test
    void letsTheOwnerSeeEverything() {
        DiscordChannelAccess.Guild guild =
                new DiscordChannelAccess.Guild(GUILD, USER, List.of(new DiscordChannelAccess.Role(GUILD, "0")));

        assertThat(access(List.of(), guild, channel(overwrite(GUILD, 0, "0", VIEW)))
                        .canView())
                .isTrue();
    }

    /** 다른 길드의 채널은 이 연동의 방이 아니다. */
    @Test
    void doesNotCountAChannelOfAnotherGuild() {
        DiscordChannelAccess.Channel elsewhere = new DiscordChannelAccess.Channel("guild-2", List.of());

        assertThat(access(List.of(), guild(VIEW), elsewhere).canView()).isFalse();
    }

    private static DiscordChannelAccess access(
            List<String> roles, DiscordChannelAccess.Guild guild, DiscordChannelAccess.Channel channel) {
        return new DiscordChannelAccess(USER, new DiscordChannelAccess.Member(roles), guild, channel);
    }

    /** @everyone(id = 길드 id)과 역할 하나. 역할은 따로 권한이 없다. */
    private static DiscordChannelAccess.Guild guild(String everyone) {
        return new DiscordChannelAccess.Guild(
                GUILD,
                "owner-1",
                List.of(new DiscordChannelAccess.Role(GUILD, everyone), new DiscordChannelAccess.Role("role-1", "0")));
    }

    private static DiscordChannelAccess.Channel channel(DiscordChannelAccess.Overwrite... overwrites) {
        return new DiscordChannelAccess.Channel(GUILD, List.of(overwrites));
    }

    private static DiscordChannelAccess.Overwrite overwrite(String id, int type, String allow, String deny) {
        return new DiscordChannelAccess.Overwrite(id, type, allow, deny);
    }
}
