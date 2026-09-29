package com.jaeychoi.omnime.app.api.config;

import static com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.span;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.Change;
import com.jaeychoi.omnime.app.api.config.ProposalScheduleMutatorMatrixTest.Fields;
import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator.Occurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 제안 응답의 바뀐 뒤({@code targetAfter}, {@link ProposalChangePreview})가 <b>수락했을 때 저장되는 것과 같은지</b> — 반복 계열의 두 범위
 * (모든 회차 / 이번 회차만)에서. 반복하지 않는 일정은 {@link ProposalScheduleMutatorMatrixTest}의 표 전체에서 같은 것을 본다.
 *
 * <p>계열은 9/21(월)에 시작하는 매주이고, 가리킨 회차는 9/28이다. "모든 회차"의 바뀐 뒤는 가리킨 회차가 바뀐 계열에서 어떤 모습인지다 —
 * 계열을 날짜째 옮겼으면 그 회차의 키도 따라간다.
 */
class ProposalChangePreviewTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate THIS = LocalDate.of(2026, 9, 28);
    private static final UUID TRIP_CATEGORY = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ScheduleSharingParts sharing = ScheduleSharingParts.over(schedules);

    {
        schedules.followUpdatesWith((before, after) -> overrides.reconcile(before, after, SEOUL));
    }

    private final ProposalScheduleMutator mutator = new ProposalScheduleMutator(
            new GetSchedule(schedules),
            new UpdateSchedule(
                    schedules, InMemoryScheduleCategoryOwnership.allowingAll(), userId -> Set.of(TRIP_CATEGORY)),
            new DeleteSchedule(schedules),
            null,
            null,
            overrides,
            new ReviseOccurrence(overrides),
            new CancelOccurrence(overrides),
            userId -> SEOUL,
            java.time.Clock.systemUTC(),
            sharing.access(),
            sharing.update(),
            sharing.edit(),
            sharing.courseEditor());
    private final ProposalChangePreview preview = new ProposalChangePreview(userId -> Set.of(TRIP_CATEGORY));

    /** 계열 모양. */
    enum Series {
        /** 매주 월 10~11시(요일을 적지 않음). */
        WEEKLY_TIMED,
        /** 매주 월 종일. */
        WEEKLY_ALL_DAY,
        /** 매주 월·수 10~11시(요일을 적음). */
        WEEKLY_MON_WED,
        /** 매주 월 10~11시, 9/28 회차를 9/29 14~16시로 옮겨 둠. */
        WEEKLY_WITH_MOVED,
        /** 매일 종일. */
        DAILY_ALL_DAY,
        /** 해마다 종일(9/21). */
        YEARLY_ALL_DAY
    }

    static Stream<Arguments> cases() {
        List<Arguments> all = new ArrayList<>();
        for (Series series : Series.values()) {
            for (Change change : Change.values()) {
                for (OccurrenceScope scope : OccurrenceScope.values()) {
                    all.add(Arguments.of(series, change, scope));
                }
            }
        }
        return all.stream();
    }

    @ParameterizedTest(name = "{0} × {1} × {2}")
    @MethodSource("cases")
    void theAfterValuesOfEachScopeAreWhatAcceptingThatScopeStores(Series shape, Change change, OccurrenceScope scope) {
        Schedule series = given(shape);
        LocalDate pointed = shape == Series.YEARLY_ALL_DAY ? LocalDate.of(2027, 9, 21) : THIS;
        ScheduleDraft draft = change.draft();

        ProposalChangePreview.After after = previewOf(draft, series, pointed, scope);
        String stored = accepted(series, draft, pointed, scope);

        assertThat(after.occurrenceDate()).isEqualTo(pointed);
        assertThat(shown(after)).isEqualTo(stored);
    }

    /** 여정 종류로 옮기는 변경 — 시각을 말하지 않아도 하루 종일로 접히므로 바뀐 뒤가 온다. 저장되는 것과 같다. */
    @Test
    void aMoveToAnItineraryCategoryShowsTheFoldedDay() {
        Schedule timed = schedules.given(Schedule.create(OWNER, oneOff()));
        Fields fields = new Fields();
        fields.categoryId = TRIP_CATEGORY;

        List<ProposalChangePreview.After> after =
                preview.of(fields.draft(), timed, OccurrenceOverrides.none(), SEOUL, null);
        mutator.update(proposal(fields.draft()), timed.id());

        assertThat(after).hasSize(1);
        assertThat(shown(after.getFirst())).isEqualTo("09-30 00:00~10-01 00:00 종일");
        assertThat(ProposalScheduleMutatorMatrixTest.cellOf(saved(timed), SEOUL))
                .isEqualTo("09-30 00:00~10-01 00:00 종일");
    }

    /** 이름만 바꾸는 변경에는 바뀐 뒤가 없다 — 시각이 그대로다. */
    @Test
    void aRenameHasNoAfterValues() {
        Schedule timed = schedules.given(Schedule.create(OWNER, oneOff()));
        Fields fields = new Fields();
        fields.newTitle = "스케일링";

        assertThat(preview.of(fields.draft(), timed, OccurrenceOverrides.none(), SEOUL, null))
                .isEmpty();
    }

    // ---------------------------------------------------------------- 돕는 것

    private ProposalChangePreview.After previewOf(
            ScheduleDraft draft, Schedule series, LocalDate pointed, OccurrenceScope scope) {
        return preview.of(draft, series, overrides.of(series.id()), SEOUL, pointed).stream()
                .filter(one -> one.occurrenceScope() == scope)
                .findFirst()
                .orElseThrow();
    }

    /** 그 범위로 수락한 뒤 가리킨 회차의 모습. 거절되면 예외 이름, 회차가 없으면 {@code "없음"}. */
    private String accepted(Schedule series, ScheduleDraft draft, LocalDate pointed, OccurrenceScope scope) {
        try {
            mutator.update(proposal(draft), series.id(), new Occurrence(scope == OccurrenceScope.THIS, pointed));
        } catch (RuntimeException refused) {
            return "거절 " + refused.getClass().getSimpleName();
        }
        Schedule after = saved(series);
        long days = scope == OccurrenceScope.ALL && !OccurrenceOverrides.sameRule(series, after)
                ? OccurrenceOverrides.seriesDayShift(series, after, SEOUL)
                : 0;
        return ScheduleOccurrences.of(after, SEOUL, overrides.of(series.id()))
                .occurrenceOn(pointed.plusDays(days))
                .map(found -> span(found.startAt(), found.endAt(), found.allDay(), SEOUL))
                .orElse("없음");
    }

    private static String shown(ProposalChangePreview.After after) {
        if (after.issue() == null) {
            return span(after.startAt(), after.endAt(), after.allDay(), SEOUL);
        }
        return switch (after.issue()) {
            case ALL_DAY_TIME_SHIFT -> "거절 AllDayTimeShiftException";
            case END_BEFORE_START -> "거절 InvalidScheduleTimeRangeException";
            case OCCURRENCE_GONE -> "없음";
            case NOT_APPLICABLE -> "거절 NOT_APPLICABLE";
        };
    }

    private Schedule given(Series shape) {
        Schedule series =
                switch (shape) {
                    case WEEKLY_TIMED, WEEKLY_WITH_MOVED -> input(ScheduleRecurrence.WEEKLY, false, List.of());
                    case WEEKLY_ALL_DAY -> input(ScheduleRecurrence.WEEKLY, true, List.of());
                    case WEEKLY_MON_WED -> input(ScheduleRecurrence.WEEKLY, false, List.of(1, 3));
                    case DAILY_ALL_DAY -> input(ScheduleRecurrence.DAILY, true, List.of());
                    case YEARLY_ALL_DAY -> input(ScheduleRecurrence.YEARLY, true, List.of());
                };
        Schedule stored = schedules.given(series);
        if (shape == Series.WEEKLY_WITH_MOVED) {
            overrides.given(
                    stored.id(),
                    OccurrenceOverride.of(
                            THIS,
                            OffsetDateTime.parse("2026-09-29T14:00+09:00"),
                            OffsetDateTime.parse("2026-09-29T16:00+09:00"),
                            false,
                            null,
                            null));
        }
        return stored;
    }

    private static Schedule input(ScheduleRecurrence recurrence, boolean allDay, List<Integer> weekdays) {
        OffsetDateTime start = allDay
                ? OffsetDateTime.parse("2026-09-21T00:00+09:00")
                : OffsetDateTime.parse("2026-09-21T10:00+09:00");
        return Schedule.create(
                OWNER,
                new NewSchedule(
                        "주간 회의",
                        null,
                        start,
                        allDay ? start.plusDays(1) : start.plusHours(1),
                        allDay,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        null,
                        null,
                        weekdays));
    }

    private static NewSchedule oneOff() {
        return new NewSchedule(
                "치과",
                null,
                OffsetDateTime.parse("2026-09-30T10:00+09:00"),
                OffsetDateTime.parse("2026-09-30T11:00+09:00"),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }

    private Schedule saved(Schedule schedule) {
        return schedules.findByIdAndUserId(schedule.id(), OWNER).orElseThrow();
    }

    private static ScheduleProposal proposal(ScheduleDraft draft) {
        return ScheduleProposal.pending(
                        OWNER,
                        null,
                        ProposalType.UPDATE,
                        List.of(),
                        List.of(),
                        null,
                        0.9,
                        false,
                        "바꿔줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }
}
