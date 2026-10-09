package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
import com.jaeychoi.omnime.domain.schedule.timepoll.model.MyTimePollRequest;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollBlock;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCellCount;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollPerson;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRecommendation;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRow;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AnswerTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ApplyTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CancelTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ChangeTimePollDeadline;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CloseTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CreateTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.DecideTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListTeamTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.RemindTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ViewTimePoll;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정 시간 정하기(화면 말로 "일정 조율") — 만들기·모임별 목록·상세·답하기·참여 신청·지금 마감·마감 시각·다시 알리기·정하기·취소(시간 정하기
 * 서버 설계 6절). 내가 고를 투표는 {@code GET
 * /v1/me/team-requests}의 {@code timePolls}로 나간다({@link TeamScheduleController}). 규칙은 {@code domain:schedule}의
 * {@code timepoll} 유스케이스가 정하고 여기서는 받고 그린다.
 *
 * <p>날짜·시각은 투표 시간대({@code timezone})로 읽는다 — 응답의 시각도 그 시간대의 오프셋으로 낸다.
 */
@RequiredArgsConstructor
@RestController
public class TeamTimePollController implements TeamTimePollApiSpec {

    private final CreateTimePoll createTimePoll;
    private final AnswerTimePoll answerTimePoll;
    private final ApplyTimePoll applyTimePoll;
    private final ViewTimePoll viewTimePoll;
    private final ListTeamTimePolls listTeamTimePolls;
    private final CloseTimePoll closeTimePoll;
    private final DecideTimePoll decideTimePoll;
    private final ChangeTimePollDeadline changeTimePollDeadline;
    private final RemindTimePoll remindTimePoll;
    private final CancelTimePoll cancelTimePoll;
    private final ScheduleNotes scheduleNotes;
    private final PeoplePhotos photos;
    private final GetUserProfile getUserProfile;
    private final Clock clock;
    private final VisibleTextGuard guard;
    private final BlockLenses lenses;

    @Override
    @PostMapping("/v1/teams/{teamId}/time-polls")
    public ResponseEntity<TimePollResponse> create(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @Valid @RequestBody CreateTimePollRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        guard.require("title", request.title());
        NewTimePoll input = request.toNewTimePoll(scheduleNotes.accepted(userId, request.notes(), false));
        TimePoll created = createTimePoll.create(userId, teamId, input);
        return ResponseEntity.status(HttpStatus.CREATED).body(detail(userId, created.id()));
    }

    @Override
    @GetMapping("/v1/teams/{teamId}/time-polls")
    public TimePollListResponse list(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        PeopleLens lens = lenses.of(userId);
        return new TimePollListResponse(listTeamTimePolls.list(userId, teamId).stream()
                .map(row -> TimePollSummaryResponse.from(row, lens))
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

    @Override
    @PostMapping("/v1/time-polls/{pollId}/apply")
    public TimePollResponse apply(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID pollId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        applyTimePoll.apply(userId, pollId);
        return detail(userId, pollId);
    }

    @Override
    @PostMapping("/v1/time-polls/{pollId}/close")
    public TimePollResponse close(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID pollId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        closeTimePoll.close(userId, pollId);
        return detail(userId, pollId);
    }

    @Override
    @PatchMapping("/v1/time-polls/{pollId}")
    public TimePollResponse changeDeadline(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID pollId,
            @Valid @RequestBody ChangeTimePollDeadlineRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        changeTimePollDeadline.change(userId, pollId, request.deadlineAt().toInstant());
        return detail(userId, pollId);
    }

    @Override
    @PostMapping("/v1/time-polls/{pollId}/remind")
    public TimePollResponse remind(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID pollId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        remindTimePoll.remind(userId, pollId);
        return detail(userId, pollId);
    }

    @Override
    @PostMapping("/v1/time-polls/{pollId}/decide")
    public TimePollResponse decide(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID pollId,
            @Valid @RequestBody DecideTimePollRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        decideTimePoll.decide(
                userId,
                pollId,
                request.startAt(),
                request.startDay(),
                Boolean.TRUE.equals(request.participantsCanEdit()));
        return detail(userId, pollId);
    }

    @Override
    @DeleteMapping("/v1/time-polls/{pollId}")
    public ResponseEntity<Void> cancel(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID pollId) {
        cancelTimePoll.cancel(AuthenticatedUserId.of(accessToken), pollId);
        return ResponseEntity.noContent().build();
    }

    private TimePollResponse detail(UUID userId, UUID pollId) {
        ZoneId viewer = getUserProfile.byId(userId).user().timezone();
        TimePollView view = viewTimePoll.view(userId, pollId, viewer);
        return TimePollResponse.from(
                view, photos.of(TimePollResponse.peopleOf(view)), clock.instant(), lenses.of(userId));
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
     * @param replacesPollId 다른 날짜로 다시 물을 때 갈음할 옛 조율. 같은 모임·내가 만든·모으는 중이거나 마감한 것이어야 하고(아니면 409
     *     TIME_POLL_REPLACE_INVALID), 새 조율을 만들 때 알림 없이 닫힌다(status CANCELED, closeReason REPLACED)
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
            @Valid TimePollAnswerRequest myAnswer,
            UUID replacesPollId) {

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
                    myAnswer == null ? null : myAnswer.toReply(),
                    replacesPollId);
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

    /** 마감 시각 바꾸기 — 지금보다 뒤, 첫 후보 시작보다 앞(아니면 400 TIME_POLL_DEADLINE_INVALID). */
    public record ChangeTimePollDeadlineRequest(@NotNull OffsetDateTime deadlineAt) {}

    /**
     * 정하기 — 시간대 투표({@code TIME})는 {@code startAt}, 하루 종일 투표({@code DAY})는 {@code startDay} 하나만 보낸다. 후보 밖이거나
     * 맞지 않는 칸이면 400 TIME_POLL_DECISION_OUTSIDE.
     *
     * @param startAt 시작 시각(30분 칸 시작, 그 날 가능한 시간 안에 소요 시간이 들어가야 한다)
     * @param startDay 첫날(후보 안에서 소요 일수만큼 이어진 날이 있어야 한다)
     * @param participantsCanEdit 만들 일정의 "참여자도 수정할 수 있어요". 비우면 아니다(모임 일정 만들기와 같다)
     */
    public record DecideTimePollRequest(OffsetDateTime startAt, LocalDate startDay, Boolean participantsCanEdit) {}

    /**
     * 투표 상세.
     *
     * @param days 후보 날짜 전부(날짜 선택이면 고른 날, 기간 선택이면 기간의 날), 이른 차례
     * @param dates 날짜 선택({@code DATES})으로 고른 날. 기간 선택이면 빈 목록
     * @param deadlineAt 응답 마감(투표 시간대의 오프셋)
     * @param closeReason 마감했으면 {@code ALL_ANSWERED}·{@code DEADLINE}·{@code EARLY}. 다른 날짜로 다시 물어 닫혔으면
     *     {@code REPLACED}(status {@code CANCELED})
     * @param creatorName 만든 사람의 닉네임. 익명화된 사람이거나 차단 관계인 사람이면 없다
     * @param creatorBlocked 만든 사람이 내가 차단한 사람이다 — 이름 대신 "차단한 사용자"
     * @param myAnswer {@code PENDING}·{@code AVAILABLE}·{@code NONE}
     * @param mySlotStarts 내가 칠한 30분 칸의 시작(시간대 투표)
     * @param myDays 내가 칠한 날(하루 종일 투표)
     * @param answeredCount 고른 사람 수("없어요" 포함, 만든 사람 포함)
     * @param memberCount 물어본 사람 수(만든 사람 포함)
     * @param pending 아직 고르지 않은 사람. 만든 사람에게만 있고 다른 사람에게는 null
     * @param cellCounts 칸별 가능한 사람(1명 이상인 칸만, 후보 차례). 만든 사람에게만 있고 다른 사람에게는 null
     * @param targets 만들 때 고른 멤버(다시 묻기 폼을 채운다). 만든 사람에게만 있고 다른 사람에게는 null. 멤버 모두에게 물었으면 빈 목록.
     *     참여를 신청해 들어온 사람과 지금 모임에 없는 사람은 들지 않는다
     * @param myBusy 후보 기간 안 내 일정 구간(빗금), 회차마다 한 줄과 그 이름. 하루 종일은 그 날 0시~다음 날 0시다
     * @param scheduleId 정했으면 만든 모임 일정
     * @param decidedAt 정한 때
     * @param remindedAt 마지막으로 다시 알린 때. 만든 사람에게만 있다
     * @param remindableAt 다시 알릴 수 있게 되는 때(하루 한 번). 지금 알릴 수 있거나 만든 사람이 아니면 null
     * @param recommendations 추천 시간(많아야 3개, 가능한 사람이 많은 차례·같으면 이른 시작). 마감한(CLOSED) 투표의 만든 사람에게만
     *     있고 그 밖에는 null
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
            boolean creatorBlocked,
            String myAnswer,
            OffsetDateTime myAnsweredAt,
            List<OffsetDateTime> mySlotStarts,
            List<LocalDate> myDays,
            int answeredCount,
            int memberCount,
            List<TimePollPersonResponse> pending,
            List<TimePollCellCountResponse> cellCounts,
            List<TimePollPersonResponse> targets,
            List<BusyIntervalResponse> myBusy,
            UUID scheduleId,
            OffsetDateTime decidedAt,
            OffsetDateTime remindedAt,
            OffsetDateTime remindableAt,
            List<TimePollRecommendationResponse> recommendations) {

        static TimePollResponse from(TimePollView view, Map<UUID, String> photos, Instant now, PeopleLens lens) {
            TimePoll poll = view.poll();
            ZoneId zone = poll.timezone();
            boolean owner = view.pending() != null;
            Instant remindable =
                    RemindTimePoll.nextAt(poll).filter(now::isBefore).orElse(null);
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
                    lens.name(poll.createdBy(), view.creatorName()),
                    lens.blocked(poll.createdBy()),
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
                                    .map(person -> TimePollPersonResponse.of(person, photos, lens))
                                    .toList(),
                    view.cellCounts() == null
                            ? null
                            : view.cellCounts().stream()
                                    .map(count -> TimePollCellCountResponse.of(count, zone, photos, lens))
                                    .toList(),
                    view.targets() == null
                            ? null
                            : view.targets().stream()
                                    .map(person -> TimePollPersonResponse.of(person, photos, lens))
                                    .toList(),
                    view.myBusy().stream().map(BusyIntervalResponse::of).toList(),
                    poll.scheduleId(),
                    in(zone, poll.decidedAt()),
                    owner ? in(zone, poll.remindedAt()) : null,
                    owner ? in(zone, remindable) : null,
                    view.recommendations() == null
                            ? null
                            : view.recommendations().stream()
                                    .map(recommendation ->
                                            TimePollRecommendationResponse.of(poll, recommendation, photos, lens))
                                    .toList());
        }

        /** 사진을 한 번에 물을 사람들 — 아직 안 고른 사람, 칸에 든 사람, 만들 때 고른 사람. */
        static Collection<UUID> peopleOf(TimePollView view) {
            Set<UUID> people = new LinkedHashSet<>();
            if (view.pending() != null) {
                view.pending().forEach(person -> people.add(person.userId()));
            }
            if (view.cellCounts() != null) {
                view.cellCounts().forEach(count -> count.available().forEach(person -> people.add(person.userId())));
            }
            if (view.targets() != null) {
                view.targets().forEach(person -> people.add(person.userId()));
            }
            if (view.recommendations() != null) {
                view.recommendations().forEach(recommendation -> {
                    recommendation.available().forEach(person -> people.add(person.userId()));
                    recommendation.partial().forEach(person -> people.add(person.userId()));
                });
            }
            return people;
        }
    }

    /**
     * 투표에 든 사람 한 명.
     *
     * @param name 닉네임. 익명화된 사람이거나 차단 관계인 사람이면 없다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없거나 차단 관계인 사람이면 없다
     * @param blocked 내가 차단한 사람이다(T3) — 수와 추천 시간은 실제대로이고 이름·사진만 없다. 나를 차단한 사람은 거짓이고 이름·사진만
     *     없다
     */
    public record TimePollPersonResponse(UUID userId, String name, String photoUrl, boolean blocked) {

        static TimePollPersonResponse of(TimePollPerson person, Map<UUID, String> photos, PeopleLens lens) {
            return new TimePollPersonResponse(
                    person.userId(),
                    lens.name(person.userId(), person.name()),
                    lens.photo(person.userId(), PeoplePhotos.urlOf(photos, person.userId())),
                    lens.blocked(person.userId()));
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

        static TimePollCellCountResponse of(
                TimePollCellCount count, ZoneId zone, Map<UUID, String> photos, PeopleLens lens) {
            return new TimePollCellCountResponse(
                    in(zone, count.cell().slotStart()),
                    count.cell().day(),
                    count.count(),
                    count.available().stream()
                            .map(person -> TimePollPersonResponse.of(person, photos, lens))
                            .toList());
        }
    }

    /**
     * 추천 하나("10월 15일(목) 오후 7:00~9:00 · 5명 중 4명 가능해요 · 지훈 님은 일부만 가능해요").
     *
     * @param startAt 시간대 투표의 시작(투표 시간대의 오프셋). 하루 종일 투표면 null
     * @param endAt 시간대 투표의 끝(시작 + 소요 시간). 하루 종일 투표면 null
     * @param firstDay 하루 종일 투표의 첫날. 시간대 투표면 null
     * @param lastDay 하루 종일 투표의 마지막 날(첫날 + 소요 일수 − 1). 시간대 투표면 null
     * @param availableCount 걸리는 시간 내내 가능한 사람 수
     * @param available 걸리는 시간 내내 가능한 사람, 물어본 차례
     * @param partial 일부만 가능한 사람, 물어본 차례
     */
    public record TimePollRecommendationResponse(
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            LocalDate firstDay,
            LocalDate lastDay,
            int availableCount,
            List<TimePollPersonResponse> available,
            List<TimePollPersonResponse> partial) {

        static TimePollRecommendationResponse of(
                TimePoll poll, TimePollRecommendation recommendation, Map<UUID, String> photos, PeopleLens lens) {
            TimePollBlock block = recommendation.block();
            boolean time = poll.unit() == TimePollUnit.TIME;
            return new TimePollRecommendationResponse(
                    time ? poll.startOf(block) : null,
                    time ? poll.endOf(block) : null,
                    time ? null : block.start().day(),
                    time ? null : block.last().day(),
                    recommendation.available().size(),
                    recommendation.available().stream()
                            .map(person -> TimePollPersonResponse.of(person, photos, lens))
                            .toList(),
                    recommendation.partial().stream()
                            .map(person -> TimePollPersonResponse.of(person, photos, lens))
                            .toList());
        }
    }

    /**
     * 내 일정의 회차 하나가 차지한 구간 {@code [startAt, endAt)}. 길이 없는 일정은 시작 = 끝이다. 회차마다 한 줄이다.
     *
     * @param title 그 회차의 이름(이 회차만 바꾼 이름이 있으면 그것) — 겹침 응답의 title과 같다
     */
    public record BusyIntervalResponse(String title, OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {

        static BusyIntervalResponse of(BusyInterval interval) {
            return new BusyIntervalResponse(interval.title(), interval.startAt(), interval.endAt(), interval.allDay());
        }
    }

    /** 모임 화면 "시간 모으는 중" 칸. 마감이 이른 차례. */
    public record TimePollListResponse(List<TimePollSummaryResponse> items) {}

    /**
     * 모임 화면 "시간 모으는 중" 칸의 한 줄.
     *
     * @param firstDay 첫 후보 날
     * @param lastDay 마지막 후보 날
     * @param creatorName 만든 사람의 닉네임. 익명화된 사람이거나 차단 관계인 사람이면 없다
     * @param creatorBlocked 만든 사람이 내가 차단한 사람이다 — 이름 대신 "차단한 사용자"
     * @param myAnswer 내 답 상태({@code PENDING}·{@code AVAILABLE}·{@code NONE}). 물어본 사람이 아니면(신청할 수 있는 투표) null
     * @param canApply 내가 물어본 사람이 아니고 참여를 신청할 수 있다({@code POST /v1/time-polls/{pollId}/apply})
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
            boolean creatorBlocked,
            String myAnswer,
            boolean canApply,
            int answeredCount,
            int memberCount) {

        static TimePollSummaryResponse from(TimePollRow row, PeopleLens lens) {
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
                    lens.name(poll.createdBy(), row.creatorName()),
                    lens.blocked(poll.createdBy()),
                    row.myAnswer() == null ? null : row.myAnswer().name(),
                    row.canApply(),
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
