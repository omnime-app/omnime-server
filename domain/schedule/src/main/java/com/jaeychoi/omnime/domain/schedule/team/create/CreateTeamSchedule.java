package com.jaeychoi.omnime.domain.schedule.team.create;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;

/**
 * 모임 일정을 만든다(설계 5절 {@code POST /v1/teams/{teamId}/schedules}). 주인은 만든 사람이고, 일정은 개인 일정과 같은 길로
 * 저장한 뒤 모임 칸을 적는다. 종류·색은 비운다 — 모임 일정의 색은 모임 색이고 성격은 일정에 바로 적는다.
 *
 * <p><b>누구에게.</b> 멤버 모두면 <b>지금</b> 멤버 중 만든 사람을 뺀 모두에게 참여 요청을 남기고(뒤에 들어온 멤버은 신청으로 온다)
 * 신청은 늘 받는다. 고른 멤버이면 그 사람들에게만 남기고 신청 받기는 고른 대로다(기본 받음).
 *
 * <p><b>기념일은 다르다</b>(2026-10-04 결정). 요청·신청·답 없이 지금 멤버 모두를 참여자(편집)로 넣고, 뒤에 들어오는 멤버도
 * 들어올 때 넣는다({@link IncludeInTeamAnniversaries}). 누구에게·신청 받기는 무엇을 보내도 멤버 모두·받음으로 적는다(DB 규칙).
 *
 * <p><b>여정은</b> 개인 일정의 여정처럼 하루 종일이고 반복하지 않는 모양으로 접는다.
 *
 * <p>일정·모임 칸·요청(참여자)은 한 트랜잭션이다. 하나라도 실패하면 일정도 남지 않는다. 요청 받은 사람에게는 커밋 뒤 알림이 간다
 * ({@link TeamScheduleEvents#requested}).
 */
public class CreateTeamSchedule {

    private final ScheduleRepository schedules;
    private final TeamDirectory teams;
    private final TeamScheduleRecords records;
    private final ShareLinks links;
    private final TeamScheduleEvents events;
    private final Clock clock;

    public CreateTeamSchedule(
            ScheduleRepository schedules,
            TeamDirectory teams,
            TeamScheduleRecords records,
            ShareLinks links,
            TeamScheduleEvents events,
            Clock clock) {
        this.schedules = schedules;
        this.teams = teams;
        this.records = records;
        this.links = links;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @throws TeamUnavailableException 멤버이 아니다(404) · 진행 중인 모임이 아니다(410)
     * @throws TeamScheduleAfterEndException 모임이 끝나는 때보다 뒤에 시작한다(409)
     * @throws InvalidTeamScheduleException 성격이 없다 · 고른 멤버이 비었거나 멤버이 아니거나 나 자신이다(400)
     */
    @Transactional
    public Schedule create(UUID userId, UUID teamId, NewTeamSchedule input) {
        return create(userId, teamId, input, drafted -> Schedule.create(userId, drafted));
    }

    /**
     * 모임 연동에서 찾은 제안으로 만든다(2026-10-05 연동 모임 서버 설계 8·9절). 규칙은 {@link #create}와 같고, 일정에 출처를 남긴다 —
     * {@code source='AI'}, 원본 제안 id, 어느 메신저의 어느 방인지. 개인 제안의 수락이 {@code ScheduleOrigin}으로 남기는 것과 같다.
     * 멤버가 "모임 일정으로"를 눌렀을 때 쓴다 — 모임 연동은 모임 일정을 저절로 만들지 않는다.
     */
    @Transactional
    public Schedule createFromProposal(
            UUID userId, UUID teamId, NewTeamSchedule input, UUID proposalId, ScheduleOrigin origin) {
        return create(
                userId,
                teamId,
                input,
                drafted -> Schedule.createFromInterpretation(userId, drafted, proposalId, origin));
    }

    private Schedule create(UUID userId, UUID teamId, NewTeamSchedule input, Function<NewSchedule, Schedule> draft) {
        Optional<TeamMemberRole> role = teams.roleOf(teamId, userId);
        if (role.isEmpty()) {
            throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND);
        }
        TeamLifecycle status = teams.statusOf(teamId)
                .orElseThrow(() -> new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND));
        if (status == TeamLifecycle.PENDING_DELETE && role.get() != TeamMemberRole.OWNER) {
            throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND);
        }
        if (status != TeamLifecycle.ACTIVE) {
            throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.ENDED);
        }
        if (input.categoryType() == null) {
            throw new InvalidTeamScheduleException(teamId, InvalidTeamScheduleException.Reason.CATEGORY_TYPE_MISSING);
        }
        Optional<Instant> endsAt = teams.endsAtOf(teamId);
        if (endsAt.isPresent() && input.schedule().startAt().toInstant().isAfter(endsAt.get())) {
            throw new TeamScheduleAfterEndException(teamId, endsAt.get());
        }
        List<UUID> others = teams.membersOf(teamId).stream()
                .map(TeamMembership::userId)
                .filter(member -> !member.equals(userId))
                .toList();
        TeamCategoryType type = input.categoryType();
        boolean wholeTeam = type.includesWholeTeam();
        TeamAudience audience = wholeTeam ? TeamAudience.ALL : input.audience();
        List<UUID> targets = audience == TeamAudience.ALL ? others : selected(teamId, userId, others, input);
        boolean applyOpen = audience == TeamAudience.ALL || input.applyOpen() == null || input.applyOpen();

        Schedule drafted = draft.apply(withoutPersonalFields(input.schedule()));
        Schedule created = schedules.save(type == TeamCategoryType.ITINERARY ? drafted.asItinerary() : drafted);
        ScheduleTeam team = new ScheduleTeam(created.id(), userId, teamId, audience, applyOpen, null, type, null);
        records.attach(team);
        Instant now = clock.instant();
        if (wholeTeam) {
            links.locked(created.id(), locked -> {
                targets.forEach(
                        member -> locked.addMember(member, ScheduleRole.EDITOR, null, HiddenFields.none(), now));
                return targets.size();
            });
        } else {
            List<TeamScheduleRequest> invites = targets.stream()
                    .map(target -> TeamScheduleRequest.pending(created.id(), target, TeamRequestKind.INVITE, null, now))
                    .toList();
            invites.forEach(records::save);
            events.requested(team, invites);
        }
        return created;
    }

    private static List<UUID> selected(UUID teamId, UUID creatorId, List<UUID> others, NewTeamSchedule input) {
        Set<UUID> chosen = new LinkedHashSet<>(input.targetUserIds());
        if (chosen.isEmpty()) {
            throw new InvalidTeamScheduleException(teamId, InvalidTeamScheduleException.Reason.TARGETS_EMPTY);
        }
        if (chosen.contains(creatorId)) {
            throw new InvalidTeamScheduleException(teamId, InvalidTeamScheduleException.Reason.TARGET_IS_CREATOR);
        }
        Set<UUID> members = others.stream().collect(Collectors.toSet());
        if (!members.containsAll(chosen)) {
            throw new InvalidTeamScheduleException(teamId, InvalidTeamScheduleException.Reason.TARGET_NOT_A_MEMBER);
        }
        return List.copyOf(chosen);
    }

    /** 종류·색·외부 캘린더 짝을 비운다. 나머지(반복·알림·기념일 칸)는 그대로다. */
    private static NewSchedule withoutPersonalFields(NewSchedule input) {
        return new NewSchedule(
                input.title(),
                input.description(),
                input.startAt(),
                input.endAt(),
                input.allDay(),
                input.timezone(),
                input.location(),
                null,
                null,
                input.reminderMinutesBeforeList(),
                input.recurrence(),
                input.recurrenceEndAt(),
                null,
                input.recurrenceWeekdays(),
                input.anniversarySinceYear(),
                input.milestoneDays());
    }
}
