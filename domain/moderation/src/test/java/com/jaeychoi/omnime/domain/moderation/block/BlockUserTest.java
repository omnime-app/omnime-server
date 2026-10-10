package com.jaeychoi.omnime.domain.moderation.block;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 차단은 시트에 있던 것만 정리한다. 고르지 않은 것은 그대로 두고(B6), 밖의 id는 통째로 거절한다. */
class BlockUserTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");
    private static final UUID ME = UUID.randomUUID();
    private static final UUID THEM = UUID.randomUUID();
    private static final UUID MY_TEAM = UUID.randomUUID();
    private static final UUID THEIR_TEAM = UUID.randomUUID();
    private static final UUID THEIR_EVENT = UUID.randomUUID();
    private static final UUID MY_EVENT = UUID.randomUUID();

    private final InMemoryUserBlocks blocks = new InMemoryUserBlocks();
    private final RecordingSides sides = new RecordingSides();
    private final BlockUser blockUser =
            new BlockUser(blocks, sides, userId -> !userId.equals(GONE), Clock.fixed(NOW, ZoneOffset.UTC));
    private static final UUID GONE = UUID.randomUUID();

    @Test
    void blocksAndAppliesOnlyWhatWasChosen() {
        UserBlock block =
                blockUser.block(ME, THEM, new BlockChoices(Set.of(MY_TEAM), Set.of(), Set.of(THEIR_EVENT), Set.of()));

        assertThat(block).isEqualTo(new UserBlock(ME, THEM, NOW));
        assertThat(blocks.between(THEM, ME)).isTrue();
        assertThat(sides.calls)
                .containsExactly(
                        "teams kick=[" + MY_TEAM + "] leave=[]", "schedules cancel=[" + THEIR_EVENT + "] remove=[]");
    }

    /** 아무것도 고르지 않아도 묻지 않는 정리(신청·요청·조율 응답 빼기)는 언제나 한다 — 모임·일정 쪽이 빈 선택으로 불린다. */
    @Test
    void choosingNothingStillRunsTheSilentCleanUp() {
        blockUser.block(ME, THEM, BlockChoices.none());

        assertThat(sides.calls).containsExactly("teams kick=[] leave=[]", "schedules cancel=[] remove=[]");
    }

    @Test
    void refusesChoicesThatWereNotOffered() {
        assertThatThrownBy(() ->
                        blockUser.block(ME, THEM, new BlockChoices(Set.of(THEIR_TEAM), Set.of(), Set.of(), Set.of())))
                .isInstanceOfSatisfying(InvalidBlockException.class, rejected -> assertThat(rejected.reason())
                        .isEqualTo(InvalidBlockException.Reason.CHOICE_NOT_OFFERED));
        assertThatThrownBy(() ->
                        blockUser.block(ME, THEM, new BlockChoices(Set.of(), Set.of(), Set.of(MY_EVENT), Set.of())))
                .isInstanceOf(InvalidBlockException.class);
        assertThat(blocks.between(ME, THEM)).isFalse();
        assertThat(sides.calls).isEmpty();
    }

    @Test
    void refusesSelfAndUnknownPeople() {
        assertThatThrownBy(() -> blockUser.block(ME, ME, BlockChoices.none()))
                .isInstanceOfSatisfying(InvalidBlockException.class, rejected -> assertThat(rejected.reason())
                        .isEqualTo(InvalidBlockException.Reason.SELF));
        assertThatThrownBy(() -> blockUser.block(ME, GONE, BlockChoices.none()))
                .isInstanceOf(BlockTargetNotFoundException.class);
    }

    @Test
    void blockingAgainKeepsTheFirstRowAndUnblockingIsSilentlyIdempotent() {
        blockUser.block(ME, THEM, BlockChoices.none());
        Clock later = Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC);
        new BlockUser(blocks, sides, userId -> true, later).block(ME, THEM, BlockChoices.none());

        assertThat(new ListBlockedUsers(blocks).list(ME)).containsExactly(new UserBlock(ME, THEM, NOW));
        new UnblockUser(blocks).unblock(ME, THEM);
        new UnblockUser(blocks).unblock(ME, THEM);
        assertThat(new ListBlockedUsers(blocks).list(ME)).isEmpty();
    }

    @Test
    void previewSplitsTeamsAndEventsBySide() {
        BlockPreview preview = new PreviewBlock(sides, userId -> true).preview(ME, THEM);

        assertThat(preview.teamsToKickFrom()).extracting(BlockedTeam::teamId).containsExactly(MY_TEAM);
        assertThat(preview.teamsToLeave()).extracting(BlockedTeam::teamId).containsExactly(THEIR_TEAM);
        assertThat(preview.theirEvents()).extracting(SharedEvent::scheduleId).containsExactly(THEIR_EVENT);
        assertThat(preview.myEvents()).extracting(SharedEvent::scheduleId).containsExactly(MY_EVENT);
    }

    private static final class RecordingSides implements BlockSides {

        private final List<String> calls = new ArrayList<>();

        @Override
        public List<BlockedTeam> teamsToKickFrom(UUID me, UUID them) {
            return List.of(new BlockedTeam(MY_TEAM, "내 모임"));
        }

        @Override
        public List<BlockedTeam> teamsToLeave(UUID me, UUID them) {
            return List.of(new BlockedTeam(THEIR_TEAM, "상대 모임"));
        }

        @Override
        public List<SharedEvent> upcomingSharedEvents(UUID owner, UUID member) {
            UUID id = owner.equals(THEM) ? THEIR_EVENT : MY_EVENT;
            return List.of(new SharedEvent(
                    id,
                    "등산",
                    NOW.plusSeconds(86400),
                    false,
                    false,
                    1,
                    "NONE",
                    null,
                    List.of(),
                    "Asia/Seoul",
                    null,
                    null));
        }

        @Override
        public void partTeams(UUID me, UUID them, Set<UUID> kickFromTeamIds, Set<UUID> leaveTeamIds) {
            calls.add("teams kick=" + kickFromTeamIds + " leave=" + leaveTeamIds);
        }

        @Override
        public void partSchedules(
                UUID me, UUID them, Set<UUID> cancelAttendanceEventIds, Set<UUID> removeFromEventIds) {
            calls.add("schedules cancel=" + cancelAttendanceEventIds + " remove=" + removeFromEventIds);
        }
    }
}
