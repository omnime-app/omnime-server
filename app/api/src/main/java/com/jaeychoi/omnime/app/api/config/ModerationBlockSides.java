package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.moderation.block.BlockSides;
import com.jaeychoi.omnime.domain.moderation.block.BlockedTeam;
import com.jaeychoi.omnime.domain.moderation.block.SharedEvent;
import com.jaeychoi.omnime.domain.schedule.block.BlockPairEvent;
import com.jaeychoi.omnime.domain.schedule.block.SeparateBlockedPair;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.team.block.BlockedPairTeams;

import lombok.RequiredArgsConstructor;

/**
 * 차단 쪽 창구 {@link BlockSides}를 모임·일정 유스케이스로 채운다. {@code domain:moderation}은 두 모듈을 모르므로 값을 옮겨 담는 일을
 * {@code app:api}가 한다. 규칙은 모임 쪽({@link BlockedPairTeams})과 일정 쪽({@link SeparateBlockedPair})에 있다.
 */
@RequiredArgsConstructor
final class ModerationBlockSides implements BlockSides {

    private final BlockedPairTeams teams;
    private final SeparateBlockedPair schedules;
    private final TeamDirectory directory;

    @Override
    public List<BlockedTeam> teamsToKickFrom(UUID me, UUID them) {
        return teams.ownedWithMember(me, them).stream()
                .map(team -> new BlockedTeam(team.teamId(), team.name()))
                .toList();
    }

    @Override
    public List<BlockedTeam> teamsToLeave(UUID me, UUID them) {
        return teams.joinedOwnedBy(me, them).stream()
                .map(team -> new BlockedTeam(team.teamId(), team.name()))
                .toList();
    }

    @Override
    public List<SharedEvent> upcomingSharedEvents(UUID owner, UUID member) {
        List<BlockPairEvent> events = schedules.upcoming(owner, member);
        Map<UUID, TeamCard> cards = directory.cardsOf(events.stream()
                .map(BlockPairEvent::teamId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        return events.stream()
                .map(event -> new SharedEvent(
                        event.scheduleId(),
                        event.title(),
                        event.nextStartAt(),
                        event.allDay(),
                        event.recurring(),
                        event.remainingCount(),
                        event.recurrence().name(),
                        event.recurrenceEndAt(),
                        event.recurrenceWeekdays(),
                        event.timezone().getId(),
                        event.teamId(),
                        event.teamId() == null || !cards.containsKey(event.teamId())
                                ? null
                                : cards.get(event.teamId()).name()))
                .toList();
    }

    @Override
    public void partTeams(UUID me, UUID them, Set<UUID> kickFromTeamIds, Set<UUID> leaveTeamIds) {
        teams.part(me, them, kickFromTeamIds, leaveTeamIds);
    }

    @Override
    public void partSchedules(UUID me, UUID them, Set<UUID> cancelAttendanceEventIds, Set<UUID> removeFromEventIds) {
        schedules.part(me, them, cancelAttendanceEventIds, removeFromEventIds);
    }
}
