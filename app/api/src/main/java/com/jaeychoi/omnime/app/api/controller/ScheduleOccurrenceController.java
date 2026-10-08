package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.OccurrenceOverrideResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.UpdateScheduleRequest;
import com.jaeychoi.omnime.app.api.controller.spec.ScheduleOccurrenceApiSpec;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceState;
import com.jaeychoi.omnime.domain.schedule.occurrence.PreviewSeriesEdit;
import com.jaeychoi.omnime.domain.schedule.occurrence.RestoreOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.occurrence.SplitScheduleSeries;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;

import lombok.RequiredArgsConstructor;

/**
 * 반복 일정의 회차 하나를 다룬다 — 편집 화면의 "이 일정만 / 이 일정부터 앞으로 전부"와 "원래대로".
 *
 * <p>날짜 {@code {date}}는 회차의 <b>원래 날짜</b>(사용자 프로필 시간대)다. {@code /occurrences}의 {@code originalDate},
 * 목록의 {@code occurrenceOverrides[].date}와 같은 값이다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedules/{id}")
public class ScheduleOccurrenceController implements ScheduleOccurrenceApiSpec {

    private final ReviseOccurrence reviseOccurrence;
    private final CancelOccurrence cancelOccurrence;
    private final RestoreOccurrence restoreOccurrence;
    private final SplitScheduleSeries splitScheduleSeries;
    /** 함께하는 사람의 회차 바꾸기·나누기는 소유자의 일정을 고치는 일이다. 자리를 보고 소유자 id로 부른다. */
    private final EditSharedSchedule editSharedSchedule;

    private final PreviewSeriesEdit previewSeriesEdit;
    private final GetUserProfile getUserProfile;
    private final InterpretationProvenanceLookup provenance;
    private final ListScheduleSteps steps;
    private final ListScheduleCompletions completions;
    private final ListScheduleOccurrences occurrences;
    /** "이 일정부터 앞으로 전부"는 사용자가 적은 메모를 새 계열에 적는다. 소유자의 요금제 한도로 막는다. */
    private final ScheduleNotes scheduleNotes;

    private final Clock clock;
    private final VisibleTextGuard guard;

    @Override
    @PutMapping("/occurrences/{date}")
    public OccurrenceResponse revise(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid @RequestBody ReviseOccurrenceRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        guard.requireScheduleTitle(userId, id, request.title());
        ZoneId zone = zoneOf(userId);
        HiddenFields hidden = editSharedSchedule.hiddenFor(userId, id);
        // 장소를 가린 사람의 앱은 이 회차의 장소를 모른다. 보낸 장소 대신 이 회차의 지금 장소를 둔다.
        ReviseOccurrence.Change change =
                hidden.hides(HiddenField.LOCATION) ? request.toChange().keepingLocation() : request.toChange();
        OccurrenceState state = OccurrenceState.of(
                editSharedSchedule.editOccurrence(
                        userId, id, date, zone, ownerId -> reviseOccurrence.write(ownerId, id, date, change, zone)),
                date,
                zone);
        return OccurrenceResponse.from(state, hidden);
    }

    @Override
    @DeleteMapping("/occurrences/{date}")
    public ResponseEntity<Void> cancel(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = zoneOf(userId);
        editSharedSchedule.editOccurrence(
                userId, id, date, zone, ownerId -> cancelOccurrence.cancel(ownerId, id, date, zone));
        return ResponseEntity.noContent().build();
    }

    @Override
    @DeleteMapping("/occurrences/{date}/override")
    public ResponseEntity<Void> restore(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        editSharedSchedule.editOccurrence(
                userId, id, date, zoneOf(userId), ownerId -> restoreOccurrence.restore(ownerId, id, date));
        return ResponseEntity.noContent().build();
    }

    @Override
    @PostMapping("/occurrences/{date}/split")
    public SplitResponse split(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid @RequestBody UpdateScheduleRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = zoneOf(userId);
        ScheduleSeriesSplits.Split split = editSharedSchedule.splitSeries(
                userId, id, request.toScheduleUpdate(request.description()), (ownerId, update) -> {
                    scheduleNotes.requireWithinPlan(ownerId, update.description());
                    return splitScheduleSeries.split(ownerId, id, date, update, zone);
                });
        HiddenFields hidden = editSharedSchedule.hiddenFor(userId, id);
        return new SplitResponse(
                split.previous()
                        .map(previous -> responseFor(userId, previous, hidden))
                        .orElse(null),
                responseFor(userId, split.next(), hidden));
    }

    @Override
    @PostMapping("/series-edit-preview")
    public SeriesEditPreviewResponse previewSeriesEdit(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateScheduleRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = zoneOf(userId);
        PreviewSeriesEdit.Impact impact = editSharedSchedule.asEditor(
                userId,
                id,
                // 미리 보기는 적지 않으므로 메모 길이를 재지 않는다.
                request.toScheduleUpdate(request.description()),
                (ownerId, update) -> previewSeriesEdit.preview(ownerId, id, update, zone));
        HiddenFields hidden = editSharedSchedule.hiddenFor(userId, id);
        List<OccurrenceOverrideResponse> dropped =
                hidden.applyTo(OccurrenceOverrides.of(impact.dropped())).all().stream()
                        .map(OccurrenceOverrideResponse::from)
                        .toList();
        return new SeriesEditPreviewResponse(impact.dropped().size(), dropped);
    }

    private ZoneId zoneOf(UUID userId) {
        return getUserProfile.byId(userId).user().timezone();
    }

    /** 나눈 계열 한 벌. 함께하는 사람에게 가린 칸(메모·장소·하위 작업·회차 장소)은 뺀다. */
    private ScheduleResponse responseFor(UUID userId, Schedule schedule, HiddenFields hidden) {
        return ScheduleResponse.from(
                hidden.applyTo(schedule),
                provenance.ofInterpretation(userId, schedule.interpretationId()).orElse(null),
                hidden.applyToSteps(steps.forSchedule(schedule.id())),
                completions.forSchedule(schedule.id(), LocalDate.now(clock)),
                hidden.applyTo(occurrences
                        .overridesOf(userId, List.of(schedule))
                        .getOrDefault(schedule.id(), OccurrenceOverrides.none())));
    }

    /**
     * 그 회차의 모습 전체. 계열에서 나오는 원래 회차와 견줘 <b>다른 칸만</b> 예외로 남고, 전부 같으면 예외가 없어진다(=
     * 원래대로).
     *
     * <p>{@code startAt}이 비면 시각은 그대로다. {@code allDay}가 비면 계열의 것이다. 종일인데 {@code endAt}이 비면 계열 한
     * 회차의 길이(없으면 하루)로 채운다. {@code title}·{@code location}이 비었거나 계열과 같으면 계열의 것을 쓴다.
     * {@code location}이 빈 글이면 "이 회차는 장소 없음"이다.
     */
    public record ReviseOccurrenceRequest(
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            @Size(min = 1, max = 255) String title,
            @Size(max = 255) String location) {

        ReviseOccurrence.Change toChange() {
            return new ReviseOccurrence.Change(startAt, endAt, allDay, title, location);
        }
    }

    /**
     * 회차 하나의 지금 모습.
     *
     * @param originalDate 원래 날짜(키)
     * @param occurrenceStartAt 이 회차의 시작(옮겼으면 옮긴 시각). 지운 회차면 비어 있다
     * @param occurrenceEndAt 이 회차의 끝. 지운 회차면 비어 있다
     * @param allDay 이 회차가 종일인가. 지운 회차면 비어 있다
     * @param title 이 회차의 이름(이 회차만 바꾼 이름이 없으면 계열의 이름). 지운 회차면 비어 있다
     * @param location 이 회차의 장소. 지운 회차면 비어 있다
     * @param cancelled 지운 회차인가
     * @param overridden 예외가 있는가(옮김·이름·장소)
     * @param override 이 회차의 예외. 원래대로면 비어 있다
     */
    public record OccurrenceResponse(
            UUID scheduleId,
            LocalDate originalDate,
            OffsetDateTime occurrenceStartAt,
            OffsetDateTime occurrenceEndAt,
            Boolean allDay,
            String title,
            String location,
            boolean cancelled,
            boolean overridden,
            OccurrenceOverrideResponse override) {

        /** 함께하는 사람에게 가린 장소는 뺀다 — 이 회차의 장소도, 예외에 적힌 장소도. */
        static OccurrenceResponse from(OccurrenceState state, HiddenFields hidden) {
            Optional<ScheduleOccurrence> occurrence = state.occurrence().map(hidden::applyTo);
            Optional<OccurrenceOverride> override = state.override()
                    .flatMap(found -> hidden.applyTo(OccurrenceOverrides.of(List.of(found)))
                            .on(found.date()));
            return new OccurrenceResponse(
                    state.schedule().id(),
                    state.originalDate(),
                    occurrence.map(ScheduleOccurrence::startAt).orElse(null),
                    occurrence.map(ScheduleOccurrence::endAt).orElse(null),
                    occurrence.map(ScheduleOccurrence::allDay).orElse(null),
                    occurrence.map(ScheduleOccurrence::title).orElse(null),
                    occurrence.map(ScheduleOccurrence::location).orElse(null),
                    state.cancelled(),
                    occurrence.map(ScheduleOccurrence::overridden).orElse(false),
                    override.map(OccurrenceOverrideResponse::from).orElse(null));
        }
    }

    /**
     * @param previous 끝을 전날로 당긴 옛 계열. 그날이 계열의 첫 회차라 쪼개지 않았으면 비어 있다
     * @param next 그날부터 도는 새 계열(쪼개지 않았으면 고친 그 계열)
     */
    public record SplitResponse(ScheduleResponse previous, ScheduleResponse next) {}

    /**
     * @param droppedCount 이 수정을 저장하면 원래대로 돌아가는(사라지는) 회차 예외 수
     * @param dropped 그 예외들(원래 날짜 순)
     */
    public record SeriesEditPreviewResponse(int droppedCount, List<OccurrenceOverrideResponse> dropped) {}
}
