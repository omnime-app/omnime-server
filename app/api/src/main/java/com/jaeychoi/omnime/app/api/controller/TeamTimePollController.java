package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.TeamRefResponse;
import com.jaeychoi.omnime.app.api.controller.spec.TeamTimePollApiSpec;
import com.jaeychoi.omnime.domain.schedule.conflict.BusyInterval;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.poll.AnswerTimePoll;
import com.jaeychoi.omnime.domain.schedule.team.poll.CreateTimePoll;
import com.jaeychoi.omnime.domain.schedule.team.poll.ListTeamTimePolls;
import com.jaeychoi.omnime.domain.schedule.team.poll.MyTimePollRequest;
import com.jaeychoi.omnime.domain.schedule.team.poll.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePoll;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollCellCount;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollPerson;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollRow;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollView;
import com.jaeychoi.omnime.domain.schedule.team.poll.ViewTimePoll;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정 시간 정하기 — 만들기·모임별 목록·상세·답하기(시간 정하기 서버 설계 6절). 내가 고를 투표는 {@code GET
 * /v1/me/team-requests}의 {@code timePolls}로 나간다({@link TeamScheduleController}). 규칙은 {@code domain:schedule}의
 * {@code team.poll} 유스케이스가 정하고 여기서는 받고 그린다.
 *
 * <p>날짜·시각은 투표 시간대({@code timezone})로 읽는다 — 응답의 시각도 그 시간대의 오프셋으로 낸다.
 */
@RequiredArgsConstructor
@RestController
public class TeamTimePollController implements TeamTimePollApiSpec {

    private final CreateTimePoll createTimePoll;
    private final AnswerTimePoll answerTimePoll;
    private final ViewTimePoll viewTimePoll;
    private final ListTeamTimePolls listTeamTimePolls;
    private final ScheduleNotes scheduleNotes;
    private final PeoplePhotos photos;
    private final GetUserProfile getUserProfile;

    @Override
    @PostMapping("/v1/teams/{teamId}/time-polls")
    public ResponseEntity<TimePollResponse> create(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @Valid @RequestBody CreateTimePollRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        NewTimePoll input = request.toNewTimePoll(scheduleNotes.accepted(userId, request.notes(), false));
        TimePoll created = createTimePoll.create(userId, teamId, input);
        return ResponseEntity.status(HttpStatus.CREATED).body(detail(userId, created.id()));
    }

    @Override
    @GetMapping("/v1/teams/{teamId}/time-polls")
    public TimePollListResponse list(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        return new TimePollListResponse(listTeamTimePolls.list(userId, teamId).stream()
                .map(TimePollSummaryResponse::from)
                .toList());
    }

    @Override
    @GetMapping("/v1/time-polls/{pollId}")
    public TimePollResponse get(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID pollId) {
        return detail(AuthenticatedUserId.of(accessToken), pollId);
    }

    @Override
    @PutMapping("/v1/time-polls/{pollId}/answer")
    public TimePollResponse answer(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID pollId,
            @Valid @RequestBody TimePollAnswerRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        answerTimePoll.answer(userId, pollId, request.toReply());
        return detail(userId, pollId);
    }

    private TimePollResponse detail(UUID userId, UUID pollId) {
        ZoneId viewer = getUserProfile.byId(userId).user().timezone();
        TimePollView view = viewTimePoll.view(userId, pollId, viewer);
        return TimePollResponse.from(view, photos.of(TimePollResponse.peopleOf(view)));
    }

    /**
     * 시간 투표 만들기.
     *
     * @param title 일정 이름(정할 때 그대로)
     * @param categoryType 성격 — {@code PLAIN}·{@code ITINERARY}만(다른 것은 400 TIME_POLL_CATEGORY)
     * @param audience 누구에게({@code ALL}·{@code SELECTED}). 비우면 멤버 모두
     * @param targetUserIds 고른 멤버. {@code SELECTED}일 때만 본다. 나 자신은 넣지 않는다(늘 든다)
     * @param applyOpen 신청 받기. 비우면 받는다. {@code ALL}이면 늘 받는다
     * @param unit {@code TIME}(시간대 — 30분 칸) · {@code DAY}(하루 종일 — 하루 칸)
     * @param dateMode {@code DATES}(날짜 선택 — {@code dates}) · {@code RANGE}(기간 선택 — {@code rangeStart}~{@code rangeEnd})
     * @param windowStart {@code TIME}의 가능한 시간 시작("18:00", 30분 경계)
     * @param windowEnd {@code TIME}의 가능한 시간 끝("22:00", 30분 경계). "00:00"은 그날 자정(24:00)이다
     * @param durationMinutes {@code TIME}의 소요 시간(30분 단위, 가능한 시간 이하)
     * @param durationDays {@code DAY}의 소요 일수(1~28, 후보 안에 그만큼 이어진 날이 있어야 한다)
     * @param deadlineAt 응답 마감. 비우면 첫 날짜 전날 오후 9시(투표 시간대)
     * @param timezone 날짜·시각을 읽는 기준 — 만든 사람의 시간대
     * @param notes 메모. 글자 수는 내 요금제로 막는다(402 SCHEDULE_NOTES_LIMIT)
     * @param myAnswer 내(만든 사람) 답. 반드시 있어야 한다(400 TIME_POLL_CREATOR_ANSWER_REQUIRED)
     */
    public record CreateTimePollRequest(
            @NotBlank @Size(max = 100) String title,
            @NotNull TeamCategoryType categoryType,
            TeamAudience audience,
            @Size(max = 100) List<@NotNull UUID> targetUserIds,
            Boolean applyOpen,
            @NotNull TimePollUnit unit,
            @NotNull TimePollDateMode dateMode,
            @Size(max = 100) List<@NotNull LocalDate> dates,
            LocalDate rangeStart,
            LocalDate rangeEnd,
            LocalTime windowStart,
            LocalTime windowEnd,
            Integer durationMinutes,
            Integer durationDays,
            OffsetDateTime deadlineAt,
            @NotBlank String timezone,
            @Size(max = 255) String location,
            String notes,
            @Size(max = 20) List<Integer> reminderMinutesBeforeList,
            @Valid TimePollAnswerRequest myAnswer) {

        NewTimePoll toNewTimePoll(String acceptedNotes) {
            return new NewTimePoll(
                    title,
                    categoryType,
                    audience,
                    targetUserIds,
                    applyOpen,
                    unit,
                    dateMode,
                    dates,
                    rangeStart,
                    rangeEnd,
                    windowStart,
                    windowEnd,
                    durationMinutes,
                    durationDays,
                    deadlineAt == null ? null : deadlineAt.toInstant(),
                    timezone,
                    location,
                    acceptedNotes,
                    reminderMinutesBeforeList,
                    myAnswer == null ? null : myAnswer.toReply());
        }
    }

    /**
     * 답 — 통째로 갈아 끼운다. 칸 목록이거나 {@code none: true}("되는 때가 없어요")다. 둘 다 비었거나 둘 다면 400
     * TIME_POLL_ANSWER_INVALID.
     *
     * @param slotStarts 시간대 투표({@code TIME})에서 칠한 30분 칸의 시작 시각
     * @param days 하루 종일 투표({@code DAY})에서 칠한 날
     */
    public record TimePollAnswerRequest(
            boolean none,
            @Size(max = 1344) List<@NotNull OffsetDateTime> slotStarts,
            @Size(max = 1344) List<@NotNull LocalDate> days) {

        TimePollReply toReply() {
            List<TimePollCell> cells = new ArrayList<>();
            if (slotStarts != null) {
                slotStarts.forEach(slot -> cells.add(TimePollCell.slot(slot.toInstant())));
            }
            if (days != null) {
                days.forEach(day -> cells.add(TimePollCell.day(day)));
            }
            return new TimePollReply(none, cells);
        }
    }

    /**
     * 투표 상세.
     *
     * @param days 후보 날짜 전부(날짜 선택이면 고른 날, 기간 선택이면 기간의 날), 이른 차례
     * @param dates 날짜 선택({@code DATES})으로 고른 날. 기간 선택이면 빈 목록
     * @param deadlineAt 응답 마감(투표 시간대의 오프셋)
     * @param closeReason 마감했으면 {@code ALL_ANSWERED}·{@code DEADLINE}·{@code EARLY}
     * @param myAnswer {@code PENDING}·{@code AVAILABLE}·{@code NONE}
     * @param mySlotStarts 내가 칠한 30분 칸의 시작(시간대 투표)
     * @param myDays 내가 칠한 날(하루 종일 투표)
     * @param answeredCount 고른 사람 수("없어요" 포함, 만든 사람 포함)
     * @param memberCount 물어본 사람 수(만든 사람 포함)
     * @param pending 아직 고르지 않은 사람. 만든 사람에게만 있고 다른 사람에게는 null
     * @param cellCounts 칸별 가능한 사람(1명 이상인 칸만, 후보 차례). 만든 사람에게만 있고 다른 사람에게는 null
     * @param myBusy 후보 기간 안 내 일정 구간(빗금). 하루 종일은 그 날 0시~다음 날 0시다
     */
    public record TimePollResponse(
            UUID id,
            TeamRefResponse team,
            String title,
            String categoryType,
            String audience,
            boolean applyOpen,
            String unit,
            String dateMode,
            List<LocalDate> days,
            List<LocalDate> dates,
            LocalDate rangeStart,
            LocalDate rangeEnd,
            LocalTime windowStart,
            LocalTime windowEnd,
            Integer durationMinutes,
            Integer durationDays,
            String timezone,
            OffsetDateTime deadlineAt,
            String location,
            String notes,
            List<Integer> reminderMinutesBeforeList,
            String status,
            String closeReason,
            OffsetDateTime closedAt,
            OffsetDateTime createdAt,
            UUID creatorId,
            String creatorName,
            String myAnswer,
            OffsetDateTime myAnsweredAt,
            List<OffsetDateTime> mySlotStarts,
            List<LocalDate> myDays,
            int answeredCount,
            int memberCount,
            List<TimePollPersonResponse> pending,
            List<TimePollCellCountResponse> cellCounts,
            List<BusyIntervalResponse> myBusy) {

        static TimePollResponse from(TimePollView view, Map<UUID, String> photos) {
            TimePoll poll = view.poll();
            ZoneId zone = poll.timezone();
            return new TimePollResponse(
                    poll.id(),
                    new TeamRefResponse(
                            view.team().teamId(),
                            view.team().name(),
                            view.team().color()),
                    poll.title(),
                    poll.categoryType().name(),
                    poll.audience().name(),
                    poll.applyOpen(),
                    poll.unit().name(),
                    poll.dateMode().name(),
                    poll.days(),
                    poll.dates(),
                    poll.rangeStart(),
                    poll.rangeEnd(),
                    poll.windowStart(),
                    poll.windowEnd(),
                    poll.durationMinutes(),
                    poll.durationDays(),
                    zone.getId(),
                    in(zone, poll.deadlineAt()),
                    poll.location(),
                    poll.notes(),
                    poll.reminderMinutesBeforeList(),
                    poll.status().name(),
                    poll.closeReason() == null ? null : poll.closeReason().name(),
                    in(zone, poll.closedAt()),
                    in(zone, poll.createdAt()),
                    poll.createdBy(),
                    view.creatorName(),
                    view.me().answer().name(),
                    in(zone, view.me().answeredAt()),
                    view.myCells().stream()
                            .filter(cell -> cell.slotStart() != null)
                            .map(cell -> in(zone, cell.slotStart()))
                            .toList(),
                    view.myCells().stream()
                            .filter(cell -> cell.day() != null)
                            .map(TimePollCell::day)
                            .toList(),
                    view.answeredCount(),
                    view.memberCount(),
                    view.pending() == null
                            ? null
                            : view.pending().stream()
                                    .map(person -> TimePollPersonResponse.of(person, photos))
                                    .toList(),
                    view.cellCounts() == null
                            ? null
                            : view.cellCounts().stream()
                                    .map(count -> TimePollCellCountResponse.of(count, zone, photos))
                                    .toList(),
                    view.myBusy().stream().map(BusyIntervalResponse::of).toList());
        }

        /** 사진을 한 번에 물을 사람들 — 아직 안 고른 사람과 칸에 든 사람. */
        static Collection<UUID> peopleOf(TimePollView view) {
            Set<UUID> people = new LinkedHashSet<>();
            if (view.pending() != null) {
                view.pending().forEach(person -> people.add(person.userId()));
            }
            if (view.cellCounts() != null) {
                view.cellCounts().forEach(count -> count.available().forEach(person -> people.add(person.userId())));
            }
            return people;
        }
    }

    /**
     * 투표에 든 사람 한 명.
     *
     * @param name 닉네임. 익명화된 사람이면 없다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없으면 없다
     */
    public record TimePollPersonResponse(UUID userId, String name, String photoUrl) {

        static TimePollPersonResponse of(TimePollPerson person, Map<UUID, String> photos) {
            return new TimePollPersonResponse(
                    person.userId(), person.name(), PeoplePhotos.urlOf(photos, person.userId()));
        }
    }

    /**
     * 칸 하나에 되는 사람들.
     *
     * @param slotStart 시간대 투표의 30분 칸 시작. 하루 종일 투표면 null
     * @param day 하루 종일 투표의 날. 시간대 투표면 null
     */
    public record TimePollCellCountResponse(
            OffsetDateTime slotStart, LocalDate day, int count, List<TimePollPersonResponse> people) {

        static TimePollCellCountResponse of(TimePollCellCount count, ZoneId zone, Map<UUID, String> photos) {
            return new TimePollCellCountResponse(
                    in(zone, count.cell().slotStart()),
                    count.cell().day(),
                    count.count(),
                    count.available().stream()
                            .map(person -> TimePollPersonResponse.of(person, photos))
                            .toList());
        }
    }

    /** 내 일정이 차지한 구간 하나 {@code [startAt, endAt)}. 길이 없는 일정은 시작 = 끝이다. */
    public record BusyIntervalResponse(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {

        static BusyIntervalResponse of(BusyInterval interval) {
            return new BusyIntervalResponse(interval.startAt(), interval.endAt(), interval.allDay());
        }
    }

    /** 모임 화면 "시간 모으는 중" 칸. 마감이 이른 차례. */
    public record TimePollListResponse(List<TimePollSummaryResponse> items) {}

    /**
     * 모임 화면 "시간 모으는 중" 칸의 한 줄.
     *
     * @param firstDay 첫 후보 날
     * @param lastDay 마지막 후보 날
     * @param myAnswer 내 답 상태({@code PENDING}·{@code AVAILABLE}·{@code NONE})
     * @param answeredCount 고른 사람 수("없어요" 포함)
     * @param memberCount 물어본 사람 수(만든 사람 포함)
     */
    public record TimePollSummaryResponse(
            UUID id,
            String title,
            String categoryType,
            String unit,
            String dateMode,
            LocalDate firstDay,
            LocalDate lastDay,
            LocalTime windowStart,
            LocalTime windowEnd,
            Integer durationMinutes,
            Integer durationDays,
            String timezone,
            OffsetDateTime deadlineAt,
            String status,
            String closeReason,
            UUID creatorId,
            String creatorName,
            String myAnswer,
            int answeredCount,
            int memberCount) {

        static TimePollSummaryResponse from(TimePollRow row) {
            TimePoll poll = row.poll();
            ZoneId zone = poll.timezone();
            List<LocalDate> days = poll.days();
            return new TimePollSummaryResponse(
                    poll.id(),
                    poll.title(),
                    poll.categoryType().name(),
                    poll.unit().name(),
                    poll.dateMode().name(),
                    days.getFirst(),
                    days.getLast(),
                    poll.windowStart(),
                    poll.windowEnd(),
                    poll.durationMinutes(),
                    poll.durationDays(),
                    zone.getId(),
                    in(zone, poll.deadlineAt()),
                    poll.status().name(),
                    poll.closeReason() == null ? null : poll.closeReason().name(),
                    poll.createdBy(),
                    row.creatorName(),
                    row.myAnswer().name(),
                    row.answeredCount(),
                    row.memberCount());
        }
    }

    /**
     * 내가 고를 시간 투표 하나({@code GET /v1/me/team-requests}의 {@code timePolls}).
     *
     * @param askedAt 물어본 때(투표를 만든 때)
     */
    public record MyTimePollRequestResponse(
            UUID pollId,
            String title,
            String categoryType,
            String unit,
            LocalDate firstDay,
            LocalDate lastDay,
            String timezone,
            OffsetDateTime deadlineAt,
            OffsetDateTime askedAt,
            TeamRefResponse team,
            UUID creatorId,
            String creatorName) {

        static MyTimePollRequestResponse from(MyTimePollRequest item) {
            TimePoll poll = item.poll();
            ZoneId zone = poll.timezone();
            List<LocalDate> days = poll.days();
            return new MyTimePollRequestResponse(
                    poll.id(),
                    poll.title(),
                    poll.categoryType().name(),
                    poll.unit().name(),
                    days.getFirst(),
                    days.getLast(),
                    zone.getId(),
                    in(zone, poll.deadlineAt()),
                    in(zone, poll.createdAt()),
                    new TeamRefResponse(
                            item.team().teamId(),
                            item.team().name(),
                            item.team().color()),
                    poll.createdBy(),
                    item.creatorName());
        }
    }

    private static OffsetDateTime in(ZoneId zone, Instant instant) {
        return instant == null ? null : instant.atZone(zone).toOffsetDateTime();
    }
}
