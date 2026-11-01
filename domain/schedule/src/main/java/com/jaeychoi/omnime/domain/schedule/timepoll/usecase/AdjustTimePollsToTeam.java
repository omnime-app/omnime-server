package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 모임의 사람·수명이 바뀔 때 시간 투표를 맞춘다(설계 4절 ③). 모임 쪽이 멤버 줄을 바꾸는 <b>같은 트랜잭션</b>에서 부른다 — 모임 쪽
 * 창구({@code TeamSchedules})를 채우는 {@code app:api}가 잇는다. 잠금은 지금 순서(사용자 → 모임) 뒤에 이 모임의 모으는 중·마감 투표
 * 행들을 id 차례로 잡는다.
 *
 * <ul>
 *   <li><b>들어옴</b> — 멤버 모두에게 묻는 모으는 중 투표마다 물어본 사람에 넣고(JOINED_TEAM, 아직 고르지 않음) "물어봐요"를 보낸다.
 *       자동 마감이 그 사람을 기다린다.
 *   <li><b>나감·내보내짐</b> — 그 사람이 만든 투표는 그만둔다(알림 없음, 넘길 사람이 없다). 아니면 그 사람의 줄과 칸을 지우고, 모으는
 *       중인데 남은 사람이 모두 골랐으면 바로 마감하고 만든 사람에게 "모두 답했어요"를 보낸다.
 *   <li><b>모임이 끝남·삭제 대기</b> — 모으는 중·마감 투표를 모두 그만둔다(알림 없음). 되살려도 투표는 되살리지 않는다.
 * </ul>
 */
public class AdjustTimePollsToTeam {

    private final TimePolls polls;
    private final TeamTimePollEvents events;
    private final BlockedPeople blocked;
    private final Clock clock;

    public AdjustTimePollsToTeam(TimePolls polls, TeamTimePollEvents events, Clock clock) {
        this(polls, events, BlockedPeople.NONE, clock);
    }

    /** 들어온 사람과 차단 관계인 사람이 만든 투표에는 넣지 않는다(S5와 같다). */
    public AdjustTimePollsToTeam(TimePolls polls, TeamTimePollEvents events, BlockedPeople blocked, Clock clock) {
        this.polls = polls;
        this.events = events;
        this.blocked = blocked;
        this.clock = clock;
    }

    @Transactional
    public void memberJoined(UUID teamId, UUID userId) {
        Set<UUID> apart = blocked.of(userId);
        for (TimePoll poll : polls.lockLiveOfTeam(teamId)) {
            if (!poll.isOpen() || poll.audience() != TeamAudience.ALL || apart.contains(poll.createdBy())) {
                continue;
            }
            if (polls.addMember(poll.id(), TimePollMember.asked(userId, TimePollJoinedVia.JOINED_TEAM))) {
                events.asked(poll, List.of(userId));
            }
        }
    }

    @Transactional
    public void memberLeft(UUID teamId, UUID userId) {
        Instant now = clock.instant();
        for (TimePoll poll : polls.lockLiveOfTeam(teamId)) {
            List<TimePollMember> members = polls.membersOf(poll.id());
            if (members.stream().noneMatch(member -> member.userId().equals(userId))) {
                continue;
            }
            if (userId.equals(poll.createdBy())) {
                polls.cancel(poll.id(), now);
                continue;
            }
            polls.removeMember(poll.id(), userId);
            boolean othersPending = members.stream()
                    .anyMatch(member -> member.pending() && !member.userId().equals(userId));
            if (poll.isOpen() && !othersPending) {
                polls.close(poll.id(), TimePollCloseReason.ALL_ANSWERED, now);
                events.allAnswered(poll.closed(TimePollCloseReason.ALL_ANSWERED, now));
            }
        }
    }

    @Transactional
    public void teamEnded(UUID teamId) {
        Instant now = clock.instant();
        polls.lockLiveOfTeam(teamId).forEach(poll -> polls.cancel(poll.id(), now));
    }
}
