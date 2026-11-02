package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.ChangeTeamScheduleType;
import com.jaeychoi.omnime.app.api.config.CreateTeamItinerary;
import com.jaeychoi.omnime.app.api.controller.ScheduleConflictController.ConflictSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.CourseStopRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.LunarBody;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ReconfirmResponse;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.MyTimePollRequestResponse;
import com.jaeychoi.omnime.app.api.controller.spec.TeamScheduleApiSpec;
import com.jaeychoi.omnime.domain.schedule.conflict.ConflictSummary;
import com.jaeychoi.omnime.domain.schedule.conflict.FindScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.create.ChangeParticipantsCanEdit;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.list.ListMyTeamRequests;
import com.jaeychoi.omnime.domain.schedule.team.list.ListTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.MyTeamRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamSchedulePage;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamSchedulePerson;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamInvite;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamReconfirm;
import com.jaeychoi.omnime.domain.schedule.team.respond.ApplyToTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.DecideTeamApplication;
import com.jaeychoi.omnime.domain.schedule.team.respond.DismissTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.ReconfirmAnswered;
import com.jaeychoi.omnime.domain.schedule.team.respond.RejoinTeamAnniversary;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamResponder;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleResponses;
import com.jaeychoi.omnime.domain.schedule.team.respond.ViewTeamScheduleResponses;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListMyTimePollRequests;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정 — 만들기·모임 화면 일정 칸·내가 답할 것, 참여 요청에 답하기·참여 신청·관심 없음·신청 받기·답 현황·성격 바꾸기·기념일
 * 다시 넣기.
 * 일정 자체(상세·고치기·지우기·나가기)는 {@code /v1/schedules}가 그대로 한다. 규칙은 {@code domain:schedule}의 {@code team}
 * 유스케이스가 정하고 여기서는 받고 그린다.
 */
@RequiredArgsConstructor
@RestController
public class TeamScheduleController implements TeamScheduleApiSpec {

    private final CreateTeamSchedule createTeamSchedule;

    /** 코스를 함께 적었을 때 — 일정과 코스가 한 트랜잭션이다. */
    private final CreateTeamItinerary createTeamItinerary;

    private final ListTeamSchedules listTeamSchedules;
    private final ListMyTeamRequests listMyTeamRequests;
    private final AnswerTeamInvite answerTeamInvite;
    private final ApplyToTeamSchedule applyToTeamSchedule;
    private final DismissTeamSchedule dismissTeamSchedule;
    private final DecideTeamApplication decideTeamApplication;
    private final RejoinTeamAnniversary rejoinTeamAnniversary;
    private final AnswerTeamReconfirm answerTeamReconfirm;
    private final ViewTeamScheduleResponses viewTeamScheduleResponses;
    private final ChangeTeamScheduleType changeTeamScheduleType;
    private final ChangeParticipantsCanEdit changeParticipantsCanEdit;
    private final ScheduleNotes scheduleNotes;
    private final PeoplePhotos photos;

    /** 내가 답하는 줄에 싣는 겹치는 내 일정 — 한 페이지를 한 번에 센다. */
    private final FindScheduleConflicts findScheduleConflicts;

    private final GetUserProfile getUserProfile;

    /** 내가 고를 시간 투표 — 확인할 요청에 함께 든다. */
    private final ListMyTimePollRequests listMyTimePollRequests;

    private final VisibleTextGuard guard;
    private final BlockLenses lenses;

    @Override
    @PostMapping("/v1/teams/{teamId}/schedules")
    public ResponseEntity<TeamScheduleRowResponse> create(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @Valid @RequestBody CreateTeamScheduleRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        guard.require("title", request.title());
        List<CourseStopDraft> courseDrafts = request.courseStopDrafts();
        NewTeamSchedule input = request.toNewTeamSchedule(scheduleNotes.accepted(userId, request.description(), false));
        // 코스를 함께 적었으면 일정과 한 트랜잭션이다 — 코스가 기간 밖이거나 여정이 아니면 일정도 만들지 않는다.
        Schedule created = courseDrafts.isEmpty()
                ? createTeamSchedule.create(userId, teamId, input)
                : createTeamItinerary.create(userId, teamId, input, courseDrafts);
        TeamScheduleRow row = listTeamSchedules.rowsOf(userId, List.of(created)).getFirst();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(TeamScheduleRowResponse.from(
                        row,
                        null,
                        photos.of(TeamScheduleRowResponse.previewUserIdsOf(List.of(row))),
                        lenses.of(userId)));
    }

    @Override
    @GetMapping("/v1/teams/{teamId}/schedules")
    public TeamSchedulePageResponse list(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @RequestParam(defaultValue = "UPCOMING") TeamScheduleScope scope,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        TeamSchedulePage page = listTeamSchedules.list(userId, teamId, scope, cursor, limit);
        Map<UUID, ConflictSummary> conflicts = findScheduleConflicts.ofTeamRows(userId, zoneOf(userId), page.content());
        // 한 페이지의 미리보기 사진을 한 번에 — 사용자 질의 하나, 자산 질의 하나.
        Map<UUID, String> previewPhotos = photos.of(TeamScheduleRowResponse.previewUserIdsOf(page.content()));
        PeopleLens lens = lenses.of(userId);
        return new TeamSchedulePageResponse(
                page.content().stream()
                        .map(row -> TeamScheduleRowResponse.from(
                                row, conflicts.get(row.schedule().id()), previewPhotos, lens))
                        .toList(),
                page.nextCursor(),
                page.hasNext(),
                page.dismissedCount());
    }

    @Override
    @GetMapping("/v1/me/team-requests")
    public MyTeamRequestsResponse myRequests(@AuthenticationPrincipal Jwt accessToken) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<MyTeamRequest> found = listMyTeamRequests.list(userId);
        Map<UUID, ConflictSummary> conflicts = findScheduleConflicts.ofTeamRequests(userId, zoneOf(userId), found);
        List<MyTeamRequestResponse> items = found.stream()
                .map(item -> MyTeamRequestResponse.from(
                        item, conflicts.get(item.request().id())))
                .toList();
        List<MyTimePollRequestResponse> timePolls = listMyTimePollRequests.list(userId).stream()
                .map(MyTimePollRequestResponse::from)
                .toList();
        return new MyTeamRequestsResponse(items.size() + timePolls.size(), items, timePolls);
    }

    private ZoneId zoneOf(UUID userId) {
        return getUserProfile.byId(userId).user().timezone();
    }

    @Override
    @PutMapping("/v1/schedules/{id}/team/answer")
    public TeamPlaceResponse answer(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody AnswerRequest request) {
        return new TeamPlaceResponse(
                id, answerTeamInvite.answer(AuthenticatedUserId.of(accessToken), id, request.answer()));
    }

    @Override
    @PutMapping("/v1/schedules/{id}/team/reconfirm")
    public ReconfirmAnswerResponse reconfirm(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ReconfirmRequest request) {
        return ReconfirmAnswerResponse.from(
                id,
                answerTeamReconfirm.answer(
                        AuthenticatedUserId.of(accessToken), id, request.occurrenceDate(), request.answer()));
    }

    @Override
    @PostMapping("/v1/schedules/{id}/team/apply")
    public TeamPlaceResponse apply(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return new TeamPlaceResponse(id, applyToTeamSchedule.apply(AuthenticatedUserId.of(accessToken), id));
    }

    @Override
    @DeleteMapping("/v1/schedules/{id}/team/apply")
    public TeamPlaceResponse cancelApply(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return new TeamPlaceResponse(id, applyToTeamSchedule.cancel(AuthenticatedUserId.of(accessToken), id));
    }

    @Override
    @PutMapping("/v1/schedules/{id}/team/dismissal")
    public ResponseEntity<Void> dismiss(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        dismissTeamSchedule.dismiss(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    @Override
    @DeleteMapping("/v1/schedules/{id}/team/dismissal")
    public ResponseEntity<Void> undismiss(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        dismissTeamSchedule.undismiss(AuthenticatedUserId.of(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    @Override
    @GetMapping("/v1/schedules/{id}/team/applications")
    public List<TeamPersonResponse> applications(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<TeamResponder> applicants = viewTeamScheduleResponses.applications(userId, id);
        return TeamPersonResponse.listOf(
                applicants, photos.of(TeamPersonResponse.userIdsOf(applicants)), lenses.of(userId));
    }

    @Override
    @PostMapping("/v1/schedules/{id}/team/applications/{userId}/accept")
    public ResponseEntity<Void> acceptApplication(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @PathVariable UUID userId) {
        decideTeamApplication.accept(AuthenticatedUserId.of(accessToken), id, userId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/v1/schedules/{id}/team/applications/{userId}/decline")
    public ResponseEntity<Void> declineApplication(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id, @PathVariable UUID userId) {
        decideTeamApplication.decline(AuthenticatedUserId.of(accessToken), id, userId);
        return ResponseEntity.noContent().build();
    }

    @Override
    @GetMapping("/v1/schedules/{id}/team/responses")
    public TeamResponsesResponse responses(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        TeamScheduleResponses responses = viewTeamScheduleResponses.responses(userId, id);
        List<TeamResponder> everyone = new ArrayList<>();
        everyone.addAll(responses.participants());
        everyone.addAll(responses.pending());
        everyone.addAll(responses.declined());
        everyone.addAll(responses.noResponse());
        return TeamResponsesResponse.from(
                responses, photos.of(TeamPersonResponse.userIdsOf(everyone)), lenses.of(userId));
    }

    @Override
    @PostMapping("/v1/schedules/{id}/team/rejoin")
    public TeamPlaceResponse rejoin(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return new TeamPlaceResponse(id, rejoinTeamAnniversary.rejoin(AuthenticatedUserId.of(accessToken), id));
    }

    @Override
    @PutMapping("/v1/schedules/{id}/team/category-type")
    public ResponseEntity<Void> changeCategoryType(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ChangeCategoryTypeRequest request) {
        changeTeamScheduleType.change(
                AuthenticatedUserId.of(accessToken),
                id,
                request.categoryType(),
                request.recurrence() == null ? null : request.recurrence().name());
        return ResponseEntity.noContent().build();
    }

    @Override
    @PutMapping("/v1/schedules/{id}/team/participants-can-edit")
    public ResponseEntity<Void> changeParticipantsCanEdit(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody ChangeParticipantsCanEditRequest request) {
        changeParticipantsCanEdit.change(AuthenticatedUserId.of(accessToken), id, request.participantsCanEdit());
        return ResponseEntity.noContent().build();
    }

    /**
     * 모임 일정 만들기. 일정 칸은 {@code POST /v1/schedules}와 같고(종류·색·외부 캘린더 짝은 없다) 모임 칸이 더 붙는다.
     *
     * @param categoryType 성격. 필수
     * @param audience 누구에게({@code ALL}·{@code SELECTED}). 비우면 멤버 모두. 기념일은 무엇을 보내도 멤버 모두다
     * @param targetUserIds 고른 멤버. {@code SELECTED}일 때만 본다
     * @param applyOpen 신청 받기. 비우면 받는다. {@code ALL}과 기념일은 늘 받는다(기념일은 신청을 쓰지 않는다)
     * @param participantsCanEdit 참여자도 수정할 수 있나. 비우면 아니다 — 만든 사람만 내용을 고치고 참여자는 체크·자기 알림만
     * @param courseStops 여정의 코스. {@code POST /v1/schedules}의 {@code courseStops}와 같은 모양·규칙이다
     */
    public record CreateTeamScheduleRequest(
            @NotBlank @Size(max = 255) String title,
            /// 메모. 글자 수는 내 요금제로 막는다(402 SCHEDULE_NOTES_LIMIT).
            String description,
            @NotNull OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            @NotBlank String timezone,
            @Size(max = 255) String location,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            /// 음력으로 고른 일정이면 그 음력 날. `POST /v1/schedules`의 `lunar`와 같은 모양·규칙이다(비우면 양력).
            @Valid LunarBody lunar,
            @NotNull TeamCategoryType categoryType,
            TeamAudience audience,
            @Size(max = 100) List<@NotNull UUID> targetUserIds,
            Boolean applyOpen,
            Boolean participantsCanEdit,
            /// 여정(ITINERARY) 일정의 코스. 일정과 한 트랜잭션으로 저장한다. 여정이 아닌 성격에 실으면 422 NOT_ITINERARY, 기간 밖이면
            /// 422 COURSE_STOP_OUT_OF_RANGE다 — 개인 일정 만들기와 같다.
            @Valid @Size(max = 100) List<@NotNull CourseStopRequest> courseStops) {

        List<CourseStopDraft> courseStopDrafts() {
            return courseStops == null
                    ? List.of()
                    : courseStops.stream().map(CourseStopRequest::toDraft).toList();
        }

        NewTeamSchedule toNewTeamSchedule(String acceptedDescription) {
            return new NewTeamSchedule(
                    new NewSchedule(
                            title,
                            acceptedDescription,
                            startAt,
                            endAt,
                            allDay,
                            timezone,
                            location,
                            null,
                            null,
                            reminderMinutesBeforeList,
                            recurrence,
                            recurrenceEndAt,
                            null,
                            recurrenceWeekdays == null ? List.of() : recurrenceWeekdays,
                            anniversarySinceYear,
                            milestoneDays == null ? List.of() : milestoneDays,
                            LunarBody.toLunar(lunar)),
                    categoryType,
                    audience,
                    targetUserIds,
                    applyOpen,
                    Boolean.TRUE.equals(participantsCanEdit));
        }
    }

    /**
     * 모임 화면 일정 칸의 한 줄.
     *
     * @param myPlace 내 자리 — 화면 버튼이 이것으로 정해진다({@code ScheduleTeamResponse#myPlace})
     * @param participantCount 함께하는 사람 수(만든 사람 포함)
     * @param pendingApplicationCount 기다리는 참여 신청 수. 일정 주인에게만 있다
     * @param creatorName 일정 주인의 닉네임. 익명화된 사람이거나 차단 관계인 사람이면 없다
     * @param creatorBlocked 일정 주인이 내가 차단한 사람이다(차단할 때 그대로 두기로 한 일정) — 이름 대신 "차단한 사용자"
     * @param handedOver 만든 사람이 모임을 떠나 주인이 넘어갔다 — 그때 {@code creatorName}은 넘겨받은 관리자다. 앱의 "만든 사람이
     *     모임을 나가서 ‘…’ 님이 관리해요"
     * @param participantsCanEdit 참여자도 내용을 고칠 수 있다({@code ScheduleTeamResponse#participantsCanEdit})
     * @param conflicts 겹치는 내 일정(수·가장 이른 것). 내가 답하는 줄(INVITED·DECLINED·CAN_APPLY, 다시 묻기를 기다리는 참여 줄)에만
     *     있고 다른 줄은 null이다. 다시 묻기는 바뀐 지금 시간으로 센다
     * @param dismissed 내가 관심 없음으로 두었다 — 앱이 "참여할 수 있는 일정"과 "관심 없는 일정"을 가른다. myPlace가 CAN_APPLY일 때만
     *     참일 수 있다(자리는 그대로 CAN_APPLY)
     * @param participantPreview 함께하는 사람 중 앞의 3명까지 — 일정 주인이 먼저, 그다음 멤버가 들어온 차례. 늘 있고 주인이 늘 첫
     *     사람이다. 전체 수는 {@code participantCount}다
     */
    public record TeamScheduleRowResponse(
            UUID id,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String timezone,
            String location,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            /// 음력으로 고른 일정이면 그 음력 날. 양력 일정이면 없다.
            LunarBody lunar,
            String categoryType,
            UUID creatorId,
            String creatorName,
            boolean creatorBlocked,
            boolean handedOver,
            boolean participantsCanEdit,
            String myPlace,
            int participantCount,
            Integer pendingApplicationCount,
            ReconfirmResponse reconfirm,
            ConflictSummaryResponse conflicts,
            boolean dismissed,
            List<ParticipantPreviewResponse> participantPreview) {

        static TeamScheduleRowResponse from(
                TeamScheduleRow row, ConflictSummary conflicts, Map<UUID, String> photos, PeopleLens lens) {
            Schedule schedule = row.schedule();
            return new TeamScheduleRowResponse(
                    schedule.id(),
                    schedule.title(),
                    schedule.startAt(),
                    schedule.endAt(),
                    schedule.allDay(),
                    schedule.timezone().getId(),
                    schedule.location(),
                    schedule.recurrence(),
                    schedule.recurrenceEndAt(),
                    schedule.recurrenceWeekdays(),
                    schedule.anniversarySinceYear(),
                    schedule.milestoneDays(),
                    LunarBody.of(schedule.lunar()),
                    row.categoryType().name(),
                    schedule.userId(),
                    lens.name(schedule.userId(), row.creatorName()),
                    lens.blocked(schedule.userId()),
                    row.handedOver(),
                    row.participantsCanEdit(),
                    row.myPlace().name(),
                    row.participantCount(),
                    row.pendingApplications(),
                    ReconfirmResponse.of(row.reconfirm()),
                    ConflictSummaryResponse.from(conflicts),
                    row.dismissed(),
                    row.participantPreview().stream()
                            .map(person -> ParticipantPreviewResponse.of(person, photos, lens))
                            .toList());
        }

        /** 줄들의 미리보기에 든 사람 전부 — 사진을 한 번에 묻는다. */
        static List<UUID> previewUserIdsOf(List<TeamScheduleRow> rows) {
            return rows.stream()
                    .flatMap(row -> row.participantPreview().stream())
                    .map(TeamSchedulePerson::userId)
                    .distinct()
                    .toList();
        }
    }

    /**
     * 일정 줄의 함께하는 사람 미리보기 한 사람.
     *
     * @param name 닉네임. 익명화된 사람이거나 차단 관계인 사람이면 없다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없거나 탈퇴했거나 차단 관계인 사람이면 없다
     * @param blocked 내가 차단한 사람이다 — 수에는 들고 이름·사진은 없다. 앱은 앞으로의 일정이면 "외 N명", 지난 일정이면 "차단한
     *     사용자"로 쓴다. 나를 차단한 사람은 거짓이고 이름·사진만 없다(탈퇴한 사람과 같다)
     */
    public record ParticipantPreviewResponse(UUID userId, String name, String photoUrl, boolean blocked) {

        static ParticipantPreviewResponse of(TeamSchedulePerson person, Map<UUID, String> photos, PeopleLens lens) {
            String photoUrl = PeoplePhotos.urlOf(photos, person.userId());
            return new ParticipantPreviewResponse(
                    person.userId(),
                    lens.name(person.userId(), person.name()),
                    lens.photo(person.userId(), photoUrl),
                    lens.blocked(person.userId()));
        }
    }

    /**
     * 모임 화면 일정 칸의 한 페이지.
     *
     * @param dismissedCount 내가 이 모임에서 관심 없음으로 둔 <b>예정</b> 일정 수 — 아직 끝나지 않았고(예정 갈래와 같은 판정) 지금 자리가
     *     CAN_APPLY인 것만 센다. 지난 일정은 세지 않는다. 페이지·갈래({@code scope})와 상관없이 같은 값이다 — 앱의 "관심 없는 일정
     *     N개". 끝나지 않았는지의 기준 시각은 첫 페이지를 읽은 때다(커서가 그 시각을 실어 나른다)
     */
    public record TeamSchedulePageResponse(
            List<TeamScheduleRowResponse> content, String nextCursor, boolean hasNext, int dismissedCount) {}

    /**
     * 내가 답할 것. {@code count}가 함께 탭·예정 탭 띠의 수다 — 참여 요청·다시 묻기({@code items})와 내가 고를 시간 투표
     * ({@code timePolls})를 함께 센다.
     *
     * @param timePolls 내가 아직 고르지 않은 모으는 중 시간 투표, 마감이 이른 차례
     */
    public record MyTeamRequestsResponse(
            int count, List<MyTeamRequestResponse> items, List<MyTimePollRequestResponse> timePolls) {}

    /**
     * 내가 답할 것 하나.
     *
     * @param kind {@code INVITE}(참여 요청) · {@code RECONFIRM}(다시 묻기)
     * @param occurrenceDate 다시 묻기가 반복 일정의 한 회차에 대한 것이면 그 회차의 원래 날짜
     * @param handedOver 만든 사람이 모임을 떠나 주인이 넘어갔다 — 그때 {@code creatorName}은 넘겨받은 관리자다
     * @param conflicts 겹치는 내 일정(수·가장 이른 것). 참여 요청은 그 일정 전부(반복이면 앞으로 92일까지의 회차), 다시 묻기는 바뀐
     *     지금 시간(회차 하나에 대한 것이면 그 회차)으로 센다
     */
    public record MyTeamRequestResponse(
            UUID scheduleId,
            String kind,
            LocalDate occurrenceDate,
            OffsetDateTime requestedAt,
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String timezone,
            ScheduleRecurrence recurrence,
            /// 음력으로 고른 일정이면 그 음력 날. 양력 일정이면 없다.
            LunarBody lunar,
            String categoryType,
            TeamRefResponse team,
            UUID creatorId,
            String creatorName,
            boolean handedOver,
            ConflictSummaryResponse conflicts) {

        static MyTeamRequestResponse from(MyTeamRequest item, ConflictSummary conflicts) {
            Schedule schedule = item.schedule();
            return new MyTeamRequestResponse(
                    schedule.id(),
                    item.request().kind().name(),
                    item.request().occurrenceDate(),
                    at(item.request().createdAt()),
                    schedule.title(),
                    schedule.startAt(),
                    schedule.endAt(),
                    schedule.allDay(),
                    schedule.timezone().getId(),
                    schedule.recurrence(),
                    LunarBody.of(schedule.lunar()),
                    item.categoryType().name(),
                    new TeamRefResponse(
                            item.team().teamId(),
                            item.team().name(),
                            item.team().color()),
                    schedule.userId(),
                    item.creatorName(),
                    item.handedOver(),
                    ConflictSummaryResponse.from(conflicts));
        }
    }

    public record TeamRefResponse(UUID id, String name, String color) {}

    public record AnswerRequest(@NotNull TeamScheduleAnswer answer) {}

    /**
     * 다시 묻기에 대한 답.
     *
     * @param occurrenceDate 회차 하나에 대한 다시 묻기면 그 회차의 원래 날짜({@code team.reconfirm.occurrenceDates}의 값). 비우면 계열
     *     전체의 다시 묻기다
     * @param answer {@code JOIN}(참여할게요) · {@code DECLINE}(못 가요 — 계열이면 일정에서 빠지고, 회차면 그 회차만 빠진다)
     */
    public record ReconfirmRequest(LocalDate occurrenceDate, @NotNull TeamScheduleAnswer answer) {}

    /**
     * 다시 묻기에 답한 뒤.
     *
     * @param myPlace 답한 뒤의 내 자리. 계열에 못 간다고 해 빠졌고 이제 이 일정이 보이지 않으면 없다
     * @param reconfirm 아직 기다리는 다시 묻기
     */
    public record ReconfirmAnswerResponse(UUID scheduleId, String myPlace, ReconfirmResponse reconfirm) {

        static ReconfirmAnswerResponse from(UUID scheduleId, ReconfirmAnswered answered) {
            return new ReconfirmAnswerResponse(
                    scheduleId,
                    answered.place().map(Enum::name).orElse(null),
                    ReconfirmResponse.of(answered.reconfirm()));
        }
    }

    /**
     * @param categoryType 새 성격. 기념일과 다른 성격 사이는 409
     * @param recurrence 챌린지로 바꿀 때 쓸 반복(개인 종류의 성격 바꾸기와 같다). 비우면 지금 반복 그대로
     */
    public record ChangeCategoryTypeRequest(@NotNull TeamCategoryType categoryType, ScheduleRecurrence recurrence) {}

    /** @param participantsCanEdit 참여자도 수정할 수 있나. 끄면 참여자는 체크·자기 알림만 한다 */
    public record ChangeParticipantsCanEditRequest(@NotNull Boolean participantsCanEdit) {}

    /** 답·신청·다시 넣기 뒤의 내 자리. */
    public record TeamPlaceResponse(UUID scheduleId, String myPlace) {

        TeamPlaceResponse(UUID scheduleId, MyPlace place) {
            this(scheduleId, place.name());
        }
    }

    /**
     * 답 현황·기다리는 신청의 한 사람.
     *
     * @param name 닉네임. 익명화된 사람이거나 차단 관계인 사람이면 없다
     * @param photoUrl 프로필 사진의 공개 주소. 사진이 없거나 탈퇴했거나 차단 관계인 사람이면 없다
     * @param at 함께하는 사람은 들어온 때, 기다리는 사람은 요청·신청한 때, 못 간다고 한 사람은 답한 때
     * @param blocked 내가 차단한 사람이다 — {@link ParticipantPreviewResponse#blocked}와 같은 뜻
     */
    public record TeamPersonResponse(UUID userId, String name, String photoUrl, OffsetDateTime at, boolean blocked) {

        static List<TeamPersonResponse> listOf(List<TeamResponder> people, Map<UUID, String> photos, PeopleLens lens) {
            return people.stream()
                    .map(person -> {
                        String photoUrl = PeoplePhotos.urlOf(photos, person.userId());
                        return new TeamPersonResponse(
                                person.userId(),
                                lens.name(person.userId(), person.name()),
                                lens.photo(person.userId(), photoUrl),
                                TeamScheduleController.at(person.at()),
                                lens.blocked(person.userId()));
                    })
                    .toList();
        }

        static List<UUID> userIdsOf(List<TeamResponder> people) {
            return people.stream().map(TeamResponder::userId).distinct().toList();
        }
    }

    /** 답 현황 — 함께하는 사람(주인 제외)·답 기다림·못 가요·응답하지 않음(일정이 시작할 때까지 답이 없어 닫힘, at = 닫힌 때). */
    public record TeamResponsesResponse(
            List<TeamPersonResponse> participants,
            List<TeamPersonResponse> pending,
            List<TeamPersonResponse> declined,
            List<TeamPersonResponse> noResponse) {

        static TeamResponsesResponse from(TeamScheduleResponses responses, Map<UUID, String> photos, PeopleLens lens) {
            return new TeamResponsesResponse(
                    TeamPersonResponse.listOf(responses.participants(), photos, lens),
                    TeamPersonResponse.listOf(responses.pending(), photos, lens),
                    TeamPersonResponse.listOf(responses.declined(), photos, lens),
                    TeamPersonResponse.listOf(responses.noResponse(), photos, lens));
        }
    }

    private static OffsetDateTime at(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
