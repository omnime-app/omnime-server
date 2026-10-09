package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.TeamScheduleAfterEndException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollBlock;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollPerson;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 시간을 정한다(설계 4절 ④, {@code POST /v1/time-polls/{pollId}/decide}). 만든 사람만, 마감한 투표만. 시간대 투표는 시작 시각(30분
 * 경계, 그 날 가능한 시간 안에 소요가 들어간다), 하루 종일 투표는 첫날을 고른다 — 추천 3개 밖도 된다.
 *
 * <p><b>가능한 사람은 그 묶음의 칸을 전부 칠한 사람이다.</b> 나머지(일부만·없어요·고르지 않음)는 불참이다(정함: 전체 단위). 일정은 모임
 * 일정 만들기 길의 "답을 정해서 만들기"로 만든다({@link CreateTeamSchedule#createDecided}) — 가능한 사람은 바로 참여, 나머지는 불참.
 * 이름·장소·메모·미리 알림·성격·누구에게·신청 받기는 투표에서 옮긴다. 시간대 투표는 시작부터 소요 시간만큼, 하루 종일 투표는 첫날부터
 * 소요 일수만큼 하루 종일이다(투표 시간대).
 *
 * <p>잠금 순서는 투표 → 일정이다(설계 10절). 같은 트랜잭션에서 투표를 정함으로 바꾸고 만든 일정을 단다. 커밋 뒤 만든 사람을 뺀 물어본
 * 사람 모두(불참이 된 사람 포함 — 정함 Q-S2)에게 알린다.
 */
public class DecideTimePoll {

    private final TimePolls polls;
    private final CreateTeamSchedule createTeamSchedule;
    private final TeamTimePollEvents events;
    private final Clock clock;

    public DecideTimePoll(
            TimePolls polls, CreateTeamSchedule createTeamSchedule, TeamTimePollEvents events, Clock clock) {
        this.polls = polls;
        this.createTeamSchedule = createTeamSchedule;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @param startAt 시간대 투표의 시작 시각. 하루 종일 투표면 비운다
     * @param startDay 하루 종일 투표의 첫날. 시간대 투표면 비운다
     * @return 만든 일정
     * @throws TimePollNotFoundException 없거나 물어본 사람이 아니다(404)
     * @throws TimePollNotOwnerException 만든 사람이 아니다(403)
     * @throws TimePollAlreadyDecidedException 이미 정했다(409)
     * @throws TimePollNotClosedException 아직 모으는 중이다(409)
     * @throws TimePollClosedException 그만뒀거나 닫혔다(409)
     * @throws InvalidTimePollException 후보 밖이다(DECISION_OUTSIDE, 400)
     * @throws TeamScheduleAfterEndException 모임이 끝나는 때보다 뒤다(409)
     */
    @Transactional
    public Schedule decide(UUID userId, UUID pollId, OffsetDateTime startAt, LocalDate startDay) {
        return decide(userId, pollId, startAt, startDay, false);
    }

    /**
     * 참여자 편집을 정해서 정한다 — 투표에는 이 설정이 없고 일정을 만드는 지금 고른다(모임 일정 만들기와 같은 기본: 꺼짐).
     *
     * @param participantsCanEdit 참여자도 내용을 고칠 수 있나
     */
    @Transactional
    public Schedule decide(
            UUID userId, UUID pollId, OffsetDateTime startAt, LocalDate startDay, boolean participantsCanEdit) {
        OwnedTimePoll owned = OwnedTimePoll.lock(polls, userId, pollId).requireClosed();
        TimePoll poll = owned.poll();
        TimePollBlock block = poll.blockAt(startOf(poll, startAt, startDay))
                .orElseThrow(() -> new InvalidTimePollException(InvalidTimePollException.Reason.DECISION_OUTSIDE));
        Map<UUID, Set<TimePollCell>> cells = polls.cellsOf(pollId);
        Set<UUID> joining = TimePollRecommendations.count(block, owned.members(), cells, Map.of()).available().stream()
                .map(TimePollPerson::userId)
                .collect(Collectors.toSet());

        Schedule created = createTeamSchedule.createDecided(
                userId,
                poll.teamId(),
                new NewTeamSchedule(
                        scheduleOf(poll, block),
                        poll.categoryType(),
                        poll.audience(),
                        owned.others(),
                        poll.applyOpen(),
                        participantsCanEdit),
                joining);
        Instant now = clock.instant();
        polls.decide(pollId, created.id(), now);
        TimePoll decided = poll.decided(created.id(), now);
        List<UUID> asked = owned.members().stream().map(TimePollMember::userId).toList();
        events.decided(decided, created, asked);
        return created;
    }

    private static TimePollCell startOf(TimePoll poll, OffsetDateTime startAt, LocalDate startDay) {
        if (poll.unit() == TimePollUnit.TIME && startAt != null && startDay == null) {
            return TimePollCell.slot(startAt.toInstant());
        }
        if (poll.unit() == TimePollUnit.DAY && startDay != null && startAt == null) {
            return TimePollCell.day(startDay);
        }
        throw new InvalidTimePollException(InvalidTimePollException.Reason.DECISION_OUTSIDE);
    }

    private static NewSchedule scheduleOf(TimePoll poll, TimePollBlock block) {
        return new NewSchedule(
                poll.title(),
                poll.notes(),
                poll.startOf(block),
                poll.endOf(block),
                poll.unit() == TimePollUnit.DAY,
                poll.timezone().getId(),
                poll.location(),
                null,
                null,
                poll.reminderMinutesBeforeList(),
                ScheduleRecurrence.NONE,
                null);
    }
}
