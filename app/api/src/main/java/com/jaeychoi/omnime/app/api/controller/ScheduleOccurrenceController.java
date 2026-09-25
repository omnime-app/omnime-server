package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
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
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceState;
import com.jaeychoi.omnime.domain.schedule.occurrence.PreviewSeriesEdit;
import com.jaeychoi.omnime.domain.schedule.occurrence.RestoreOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.occurrence.SplitScheduleSeries;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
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
    private final Clock clock;

    @Override
    @PutMapping("/occurrences/{date}")
    public OccurrenceResponse revise(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid @RequestBody ReviseOccurrenceRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = zoneOf(userId);
        OccurrenceState state = editSharedSchedule.edit(
                userId, id, ownerId -> reviseOccurrence.revise(ownerId, id, date, request.toChange(), zone));
        return OccurrenceResponse.from(state);
    }

    @Override
    @DeleteMapping("/occurrences/{date}")
    public ResponseEntity<Void> cancel(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        ZoneId zone = zoneOf(userId);
        editSharedSchedule.run(userId, id, ownerId -> cancelOccurrence.cancel(ownerId, id, date, zone));
        return ResponseEntity.noContent().build();
    }

    @Override
    @DeleteMapping("/occurrences/{date}/override")
    public ResponseEntity<Void> restore(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        editSharedSchedule.run(
                AuthenticatedUserId.of(accessToken), id, ownerId -> restoreOccurrence.restore(ownerId, id, date));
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
                userId,
                id,
                request.toScheduleUpdate(),
                (ownerId, update) -> splitScheduleSeries.split(ownerId, id, date, update, zone));
        return new SplitResponse(
                split.previous().map(previous -> responseFor(userId, previous)).orElse(null),
                responseFor(userId, split.next()));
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
                request.toScheduleUpdate(),
                (ownerId, update) -> previewSeriesEdit.preview(ownerId, id, update, zone));
        List<OccurrenceOverrideResponse> dropped =
                impact.dropped().stream().map(OccurrenceOverrideResponse::from).toList();
        return new SeriesEditPreviewResponse(dropped.size(), dropped);
    }

    private ZoneId zoneOf(UUID userId) {
        return getUserProfile.byId(userId).user().timezone();
    }

    private ScheduleResponse responseFor(UUID userId, Schedule schedule) {
        return ScheduleResponse.from(
                schedule,
                provenance.ofInterpretation(userId, schedule.interpretationId()).orElse(null),
                steps.forSchedule(schedule.id()),
                completions.forSchedule(schedule.id(), LocalDate.now(clock)),
                occurrences.overridesOf(List.of(schedule)).getOrDefault(schedule.id(), OccurrenceOverrides.none()));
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

        static OccurrenceResponse from(OccurrenceState state) {
            return new OccurrenceResponse(
                    state.schedule().id(),
                    state.originalDate(),
                    state.occurrence().map(occurrence -> occurrence.startAt()).orElse(null),
                    state.occurrence().map(occurrence -> occurrence.endAt()).orElse(null),
                    state.occurrence().map(occurrence -> occurrence.allDay()).orElse(null),
                    state.occurrence().map(occurrence -> occurrence.title()).orElse(null),
                    state.occurrence().map(occurrence -> occurrence.location()).orElse(null),
                    state.cancelled(),
                    state.occurrence()
                            .map(occurrence -> occurrence.overridden())
                            .orElse(false),
                    state.override().map(OccurrenceOverrideResponse::from).orElse(null));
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
