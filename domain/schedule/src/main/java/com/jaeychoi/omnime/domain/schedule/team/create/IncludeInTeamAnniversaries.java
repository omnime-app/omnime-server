package com.jaeychoi.omnime.domain.schedule.team.create;

import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

/**
 * 모임에 들어온 사람을 그 모임의 기념일 전부에 참여자(편집)로 넣는다 — 기념일은 멤버 모두의 캘린더에 드는 일정이다(2026-10-04
 * 결정). 모임 쪽이 멤버 줄을 넣은 같은 트랜잭션에서 부른다(잠금 차례: 사용자 → 모임 → 일정). 이미 주인이거나 참여자면 그대로고,
 * 그 기념일을 스스로 뺀 적이 있으면 넣지 않는다(본인이 다시 넣는다).
 */
public class IncludeInTeamAnniversaries {

    private final TeamScheduleRecords records;
    private final ShareLinks links;
    private final BlockedPeople blocked;
    private final Clock clock;

    public IncludeInTeamAnniversaries(TeamScheduleRecords records, ShareLinks links, Clock clock) {
        this(records, links, BlockedPeople.NONE, clock);
    }

    /** 차단 관계인 사람이 주인인 기념일에는 넣지 않는다(S5) — 기념일도 그 사람이 만든 앞으로의 일정이다. */
    public IncludeInTeamAnniversaries(
            TeamScheduleRecords records, ShareLinks links, BlockedPeople blocked, Clock clock) {
        this.records = records;
        this.links = links;
        this.blocked = blocked;
        this.clock = clock;
    }

    public void memberJoined(UUID teamId, UUID userId) {
        Instant now = clock.instant();
        Set<UUID> apart = blocked.of(userId);
        for (ScheduleTeam anniversary : records.ofTeam(teamId, TeamCategoryType.ANNIVERSARY)) {
            links.locked(anniversary.scheduleId(), locked -> {
                if (apart.contains(locked.ownerId())
                        || locked.ownerId().equals(userId)
                        || locked.memberRoleOf(userId).isPresent()
                        || leftBefore(anniversary, userId)) {
                    return false;
                }
                locked.addMember(userId, ScheduleRole.EDITOR, null, HiddenFields.none(), now);
                return true;
            });
        }
    }

    /**
     * 모임을 떠났다(나가기·내보내기·되살리기에서 빠짐) — 그 모임 기념일의 "뺐다" 표식을 지운다. 다시 들어오면 새 멤버처럼 기념일에
     * 저절로 들어간다(2026-10-04 결정). 모임 쪽이 멤버 줄을 지운 같은 트랜잭션에서 부른다.
     */
    public void memberLeft(UUID teamId, UUID userId) {
        for (ScheduleTeam anniversary : records.ofTeam(teamId, TeamCategoryType.ANNIVERSARY)) {
            records.requestsOf(anniversary.scheduleId(), userId).stream()
                    .filter(request -> request.is(TeamRequestKind.INVITE, TeamRequestStatus.CANCELED))
                    .forEach(records::delete);
        }
    }

    /** 스스로 뺀 적이 있다(취소된 참여 요청 줄이 표식이다) — 본인이 다시 넣기 전까지 저절로 넣지 않는다. */
    private boolean leftBefore(ScheduleTeam anniversary, UUID userId) {
        return records.requestsOf(anniversary.scheduleId(), userId).stream()
                .anyMatch(request -> request.is(TeamRequestKind.INVITE, TeamRequestStatus.CANCELED));
    }
}
