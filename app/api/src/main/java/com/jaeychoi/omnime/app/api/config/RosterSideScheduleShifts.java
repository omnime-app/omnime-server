package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ScheduledShift;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwaps;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleShifts;
import com.jaeychoi.omnime.domain.schedule.team.ShiftBadge;
import com.jaeychoi.omnime.domain.schedule.team.ShiftSwap;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;

import lombok.RequiredArgsConstructor;

/**
 * 일정 쪽 창구 {@link ScheduleShifts}를 근무표 저장소로 채운다 — 일정 응답의 {@code team.shift}(D/E/N 약칭·근무 이름·포지션·색)와 그 근무에
 * 진행 중인 근무 바꾸기({@code team.shift.swap}, 근무 바꾸기 서버 설계 7절).
 *
 * <p>진행 중인 바꾸기는 <b>게시된 표와 같은 범위</b>로 싣는다({@code ViewRosterSwaps#onPublished}) — 그 요청의 두 사람과 모임장에게만. 상대 이름은
 * 보는 사람과 차단 관계면 빠진다(모임장은 늘 본다). 근무표마다 열린 요청을 한 번 읽는다 — 근무가 없는 목록은 조회가 늘지 않는다.
 */
@RequiredArgsConstructor
final class RosterSideScheduleShifts implements ScheduleShifts {

    private final Rosters rosters;
    private final RosterSwaps swaps;
    private final TeamDirectory teams;
    private final ScheduleMembers members;
    private final RosterBlocks blocks;

    @Override
    public Map<UUID, ShiftBadge> of(UUID viewerId, Collection<UUID> scheduleIds) {
        Map<UUID, ShiftBadge> badges = new HashMap<>();
        Map<UUID, Map<CellKey, RosterSwap>> open = new HashMap<>();
        Map<UUID, Optional<UUID>> owners = new HashMap<>();
        rosters.shiftsOfSchedules(scheduleIds).forEach((scheduleId, found) -> {
            RosterSwap swap =
                    open.computeIfAbsent(found.rosterId(), this::openCells).get(found.cell());
            ShiftSwap shown = null;
            if (swap != null) {
                boolean owner = owners.computeIfAbsent(found.teamId(), this::ownerOf)
                        .filter(viewerId::equals)
                        .isPresent();
                if (owner || swap.involves(viewerId)) {
                    shown = swapOf(swap, found, viewerId, owner);
                }
            }
            badges.put(scheduleId, badgeOf(found, shown));
        });
        return badges;
    }

    private Map<CellKey, RosterSwap> openCells(UUID rosterId) {
        Map<CellKey, RosterSwap> cells = new HashMap<>();
        swaps.open(rosterId).forEach(swap -> swap.cells().forEach(cell -> cells.put(cell.key(), swap)));
        return cells;
    }

    private Optional<UUID> ownerOf(UUID teamId) {
        return teams.membersOf(teamId).stream()
                .filter(member -> member.role() == TeamMemberRole.OWNER)
                .map(TeamMembership::userId)
                .findFirst();
    }

    /** 근무 주인의 상대 — 요청한 사람의 근무면 상대, 상대의 근무면 요청한 사람. 이름은 차단 관계면 빠진다(모임장은 늘 본다). */
    private ShiftSwap swapOf(RosterSwap swap, ScheduledShift found, UUID viewerId, boolean owner) {
        UUID counterpart = swap.counterpartOf(found.userId()).orElse(null);
        boolean named = counterpart != null && (owner || !blocks.between(viewerId, counterpart));
        String name = named ? members.nicknamesOf(List.of(counterpart)).get(counterpart) : null;
        return new ShiftSwap(swap.id(), swap.kind().name(), swap.status().name(), counterpart, name);
    }

    private static ShiftBadge badgeOf(ScheduledShift found, ShiftSwap swap) {
        Position position = found.position();
        return new ShiftBadge(
                found.rosterId(),
                found.rosterTitle(),
                found.shift().code(),
                found.shift().name(),
                position == null ? null : position.name(),
                found.shift().color(),
                found.shift().breakMinutes(),
                swap);
    }
}
