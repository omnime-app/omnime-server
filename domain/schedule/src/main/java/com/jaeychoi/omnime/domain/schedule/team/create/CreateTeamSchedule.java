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

import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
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
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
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
 * <p><b>차단 관계인 멤버는 처음부터 대상이 아니다</b>(기획 2026-10-08 S5) — 멤버 모두·기념일이어도 요청·참여자에 넣지 않고, 고른 멤버에
 * 들어 있으면 조용히 뺀다(그러고 아무도 남지 않으면 고른 멤버가 빈 것과 같다).
 *
 * <p><b>참여자 편집은 기본이 꺼짐이다</b>(2026-10-09 결정) — 만든 사람만 내용을 고치고 참여자는 체크만 한다. 켜서 만들면 참여자도
 * 고친다. 참여자의 멤버 줄은 어느 쪽이든 편집으로 적고 권한 판단이 설정으로 깎는다({@code ScheduleTeam#participantRole}).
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
    private final BlockedPeople blocked;
    private final Clock clock;
    /** 수정 기록의 첫 줄("만들었다"). */
    private final RecordScheduleEdit edits;

    public CreateTeamSchedule(
            ScheduleRepository schedules,
            TeamDirectory teams,
            TeamScheduleRecords records,
            ShareLinks links,
            TeamScheduleEvents events,
            Clock clock) {
        this(schedules, teams, records, links, events, BlockedPeople.NONE, clock);
    }

    public CreateTeamSchedule(
            ScheduleRepository schedules,
            TeamDirectory teams,
            TeamScheduleRecords records,
            ShareLinks links,
            TeamScheduleEvents events,
            BlockedPeople blocked,
            Clock clock) {
        this(schedules, teams, records, links, events, blocked, clock, RecordScheduleEdit.none());
    }

    public CreateTeamSchedule(
            ScheduleRepository schedules,
            TeamDirectory teams,
            TeamScheduleRecords records,
            ShareLinks links,
            TeamScheduleEvents events,
            BlockedPeople blocked,
            Clock clock,
            RecordScheduleEdit edits) {
        this.edits = edits;
        this.blocked = blocked;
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
        return create(userId, teamId, input, drafted -> Schedule.create(userId, drafted), null, null);
    }

    /**
     * 답을 정해서 만든다 — 시간 투표를 정할 때(시간 정하기 서버 설계 4절 ④). 문·대상은 {@link #create}와 같고 요청을 기다리지 않는다:
     * {@code joining}에 든 대상은 바로 참여자(편집)가 되고 참여 요청은 받아들인 것으로, 나머지 대상은 못 간다고 한 것으로 닫는다(답한
     * 사람 없음 — 시스템이 정했다). 그래서 내 자리는 지금 계산 그대로 "참여 중" / "불참 + 참여로 바꾸기"다. "참여를 요청했어요" 알림은
     * 보내지 않는다.
     *
     * <p>고른 멤버 중 그사이 모임을 나간 사람은 대상에서 조용히 빠진다 — 투표 동안 바뀐 모임을 거절할 까닭이 아니다. 기념일처럼 멤버 모두를
     * 넣는 성격은 투표로 오지 않는다.
     *
     * @param joining 가능한 사람. 대상이 아닌 사람은 무시한다
     */
    @Transactional
    public Schedule createDecided(UUID userId, UUID teamId, NewTeamSchedule input, Set<UUID> joining) {
        if (input.categoryType() != null && input.categoryType().includesWholeTeam()) {
            throw new IllegalArgumentException("a whole-team schedule has no answers to decide");
        }
        return create(userId, teamId, input, drafted -> Schedule.create(userId, drafted), Set.copyOf(joining), null);
    }

    /**
     * 근무표의 칸 하나를 근무로 만든다(근무표 서버 설계 4절 A). <b>주인은 그 근무를 하는 멤버</b>이고 그 사람 한 사람만의 모임 일정이다 —
     * 대상도 요청도 신청 받기도 없어 참여·응답 흐름이 닿지 않고, 모임장의 캘린더에 모두의 근무가 쌓이지 않는다. 성격은 일정(PLAIN)이라 근무를
     * 모르는 앱에도 평범한 모임 일정으로 보인다. 문(멤버인가·진행 중인가·끝나는 날)은 {@link #create}와 같다.
     *
     * @param memberId 근무하는 사람 — 일정의 주인
     * @param rosterId 이 근무를 만든 근무표(게시본 칸이 이 일정을 이어 근무 곁 줄을 적는다 — 재설계 PR-C)
     */
    @Transactional
    public Schedule createShift(UUID memberId, UUID teamId, UUID rosterId, NewSchedule schedule) {
        if (rosterId == null) {
            throw new IllegalArgumentException("a shift needs its roster");
        }
        NewTeamSchedule input =
                new NewTeamSchedule(schedule, TeamCategoryType.PLAIN, TeamAudience.SELECTED, List.of(), false, false);
        return create(
                memberId,
                teamId,
                input,
                drafted -> Schedule.create(memberId, drafted).asShiftOf(rosterId),
                Set.of(),
                rosterId);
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
                drafted -> Schedule.createFromInterpretation(userId, drafted, proposalId, origin),
                null,
                null);
    }

    /**
     * @param joining 답을 정해서 만들면 가능한 사람, 요청을 남기면 {@code null}
     * @param rosterId 근무면 그 근무표, 아니면 {@code null}
     */
    private Schedule create(
            UUID userId,
            UUID teamId,
            NewTeamSchedule input,
            Function<NewSchedule, Schedule> draft,
            Set<UUID> joining,
            UUID rosterId) {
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
        List<UUID> chosen = audience == TeamAudience.ALL
                ? others
                : joining == null ? selected(teamId, userId, others, input) : stillMembers(others, input);
        Set<UUID> apart = blocked.of(userId);
        List<UUID> targets =
                chosen.stream().filter(target -> !apart.contains(target)).toList();
        if (audience == TeamAudience.SELECTED && joining == null && targets.isEmpty()) {
            throw new InvalidTeamScheduleException(teamId, InvalidTeamScheduleException.Reason.TARGETS_EMPTY);
        }
        boolean applyOpen = audience == TeamAudience.ALL || input.applyOpen() == null || input.applyOpen();

        Schedule drafted = draft.apply(withoutPersonalFields(input.schedule()));
        Schedule created = schedules.save(type == TeamCategoryType.ITINERARY ? drafted.asItinerary() : drafted);
        ScheduleTeam team = new ScheduleTeam(
                created.id(),
                userId,
                teamId,
                audience,
                applyOpen,
                null,
                type,
                null,
                input.participantsCanEdit(),
                rosterId);
        records.attach(team);
        edits.created(created);
        Instant now = clock.instant();
        if (wholeTeam) {
            links.locked(created.id(), locked -> {
                targets.forEach(
                        member -> locked.addMember(member, ScheduleRole.EDITOR, null, HiddenFields.none(), now));
                return targets.size();
            });
        } else if (joining != null) {
            List<UUID> joined = targets.stream().filter(joining::contains).toList();
            if (!joined.isEmpty()) {
                links.locked(created.id(), locked -> {
                    joined.forEach(
                            member -> locked.addMember(member, ScheduleRole.EDITOR, null, HiddenFields.none(), now));
                    return joined.size();
                });
            }
            targets.forEach(target ->
                    records.save(TeamScheduleRequest.pending(created.id(), target, TeamRequestKind.INVITE, null, now)
                            .decided(
                                    joining.contains(target) ? TeamRequestStatus.ACCEPTED : TeamRequestStatus.DECLINED,
                                    null,
                                    now)));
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

    /** 답을 정해서 만들 때의 고른 멤버 — 지금 멤버인 사람만, 고른 차례. */
    private static List<UUID> stillMembers(List<UUID> others, NewTeamSchedule input) {
        Set<UUID> members = Set.copyOf(others);
        return input.targetUserIds().stream()
                .distinct()
                .filter(members::contains)
                .toList();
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
                input.milestoneDays(),
                input.lunar());
    }
}
