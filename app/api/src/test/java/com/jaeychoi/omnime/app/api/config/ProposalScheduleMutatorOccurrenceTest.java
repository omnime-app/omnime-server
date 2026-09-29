package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator.Occurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.OccurrenceTargetException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * AI 제안의 "이번 회차만" 반영. 계열은 그대로 두고 그 회차 하나에 예외를 둔다 — 취소는 지운 회차, 변경은 옮긴 회차·이 회차만
 * 이름·장소. 시각 계산은 계열 변경과 같은 규칙이되 기준이 그 회차의 지금 시각이다.
 */
class ProposalScheduleMutatorOccurrenceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 28);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ScheduleSharingParts sharing = ScheduleSharingParts.over(schedules);
    private final ProposalScheduleMutator mutator = new ProposalScheduleMutator(
            new GetSchedule(schedules),
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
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

    /** "이번 주 회의만 취소" — 그 회차만 지워지고 계열은 남는다. 두 번 받아들여도 성공이다. */
    @Test
    void cancelsOnlyThatOccurrence() {
        Schedule weekly = weekly(false);

        mutator.cancel(proposal(ProposalType.CANCEL, draft(null, null, null, null, null)), weekly.id(), at(MONDAY));
        mutator.cancel(proposal(ProposalType.CANCEL, draft(null, null, null, null, null)), weekly.id(), at(MONDAY));

        assertThat(schedules.findByIdAndUserId(weekly.id(), USER_ID)).isPresent();
        assertThat(occurrences(weekly).occursOn(MONDAY)).isFalse();
        assertThat(occurrences(weekly).occursOn(MONDAY.plusDays(7))).isTrue();
    }

    /** 날짜 이동·분 이동은 그 회차의 지금 시각에서 센다 — 이미 옮겨 둔 회차면 옮긴 시각이 기준이다. 길이는 그 회차의 길이다. */
    @Test
    void movesThatOccurrenceFromItsCurrentTime() {
        Schedule weekly = weekly(false);
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(
                        MONDAY,
                        OffsetDateTime.parse("2026-09-29T14:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-29T16:00:00+09:00"),
                        false,
                        null,
                        null));

        mutator.update(proposal(ProposalType.UPDATE, draft(null, 1, 30, null, null)), weekly.id(), at(MONDAY));

        ScheduleOccurrence moved = occurrences(weekly).occurrenceOn(MONDAY).orElseThrow();
        assertThat(moved.startAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-30T14:30:00+09:00").toInstant());
        assertThat(moved.endAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-30T16:30:00+09:00").toInstant());
        assertThat(schedules
                        .findByIdAndUserId(weekly.id(), USER_ID)
                        .orElseThrow()
                        .startAt())
                .as("계열은 그대로")
                .isEqualTo(weekly.startAt());
    }

    /** 새 이름·장소는 이 회차만의 것이 된다. 시각은 그대로다. */
    @Test
    void renamesOnlyThatOccurrence() {
        Schedule weekly = weekly(false);

        mutator.update(proposal(ProposalType.UPDATE, draft(null, null, null, "분기 회의", null)), weekly.id(), at(MONDAY));

        ScheduleOccurrence renamed = occurrences(weekly).occurrenceOn(MONDAY).orElseThrow();
        assertThat(renamed.title()).isEqualTo("분기 회의");
        assertThat(renamed.moved()).isFalse();
        assertThat(occurrences(weekly)
                        .occurrenceOn(MONDAY.plusDays(7))
                        .orElseThrow()
                        .title())
                .isEqualTo("주간 회의");
    }

    /** 결과가 원래 회차와 같으면 옮김이 남지 않는다 — "10시로 옮겨"를 원래 10시 회차에 받아도 예외가 생기지 않는다. */
    @Test
    void movingBackToTheOriginalLeavesNoOverride() {
        Schedule weekly = weekly(false);

        mutator.update(
                proposal(ProposalType.UPDATE, draft(LocalTime.of(10, 0), null, null, null, null)),
                weekly.id(),
                at(MONDAY));

        assertThat(overrides.of(weekly.id()).isEmpty()).isTrue();
    }

    /** 종류는 회차마다 둘 수 없다 — 종류만 온 변경은 이 대상만 실패, 다른 칸과 함께 오면 종류만 빼고 반영한다. */
    @Test
    void aCategoryCannotChangeForOneOccurrence() {
        Schedule weekly = weekly(false);
        UUID other = UUID.randomUUID();

        assertThatThrownBy(() -> mutator.update(
                        proposal(ProposalType.UPDATE, draft(null, null, null, null, other)), weekly.id(), at(MONDAY)))
                .isInstanceOfSatisfying(OccurrenceTargetException.class, e -> assertThat(e.kind())
                        .isEqualTo(OccurrenceTargetException.Kind.CATEGORY_ONLY));
        mutator.update(proposal(ProposalType.UPDATE, draft(null, null, null, "분기 회의", other)), weekly.id(), at(MONDAY));

        assertThat(schedules
                        .findByIdAndUserId(weekly.id(), USER_ID)
                        .orElseThrow()
                        .categoryId())
                .isNull();
        assertThat(occurrences(weekly).occurrenceOn(MONDAY).orElseThrow().title())
                .isEqualTo("분기 회의");
    }

    @Test
    void refusesAMinuteShiftOnAnAllDayOccurrence() {
        Schedule allDay = weekly(true);

        assertThatThrownBy(() -> mutator.update(
                        proposal(ProposalType.UPDATE, draft(null, null, 30, null, null)), allDay.id(), at(MONDAY)))
                .isInstanceOf(AllDayTimeShiftException.class);
    }

    /** 어느 회차인지 모르면·이미 지운 회차면·회차가 아닌 날짜면 이 대상만 실패다. */
    @Test
    void failsWhenTheOccurrenceIsUnknownOrGone() {
        Schedule weekly = weekly(false);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY));
        ScheduleProposal rename = proposal(ProposalType.UPDATE, draft(null, null, null, "분기 회의", null));

        assertThatThrownBy(() -> mutator.update(rename, weekly.id(), new Occurrence(true, null)))
                .isInstanceOfSatisfying(OccurrenceTargetException.class, e -> assertThat(e.kind())
                        .isEqualTo(OccurrenceTargetException.Kind.UNKNOWN));
        assertThatThrownBy(() -> mutator.update(rename, weekly.id(), at(MONDAY)))
                .isInstanceOfSatisfying(OccurrenceTargetException.class, e -> assertThat(e.kind())
                        .isEqualTo(OccurrenceTargetException.Kind.GONE));
        assertThatThrownBy(() -> mutator.cancel(
                        proposal(ProposalType.CANCEL, draft(null, null, null, null, null)),
                        weekly.id(),
                        at(MONDAY.plusDays(1))))
                .isInstanceOfSatisfying(OccurrenceTargetException.class, e -> assertThat(e.kind())
                        .isEqualTo(OccurrenceTargetException.Kind.GONE));
    }

    /** 반복이 아닌 대상에는 THIS가 와도 그 일정 자체에 반영한다. */
    @Test
    void aOneOffTargetIsChangedAsAWhole() {
        Schedule once = schedules.given(Schedule.create(USER_ID, input(ScheduleRecurrence.NONE, false)));

        mutator.cancel(proposal(ProposalType.CANCEL, draft(null, null, null, null, null)), once.id(), at(MONDAY));

        assertThat(schedules.findByIdAndUserId(once.id(), USER_ID)).isEmpty();
    }

    /**
     * 날짜를 모르는 반복 대상의 회차 — 제안 조건의 기간 안 첫 회차, 그 안에 없거나 기간이 없으면 지금 이후 다음 회차. 지운
     * 회차는 건너뛴다.
     */
    @Test
    void resolvesAnOccurrenceFromTheStoredReference() {
        Schedule weekly = weekly(false);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY.plusDays(7)));
        ProposalScheduleMutator sundayMutator = new ProposalScheduleMutator(
                new GetSchedule(schedules),
                null,
                null,
                null,
                null,
                overrides,
                null,
                null,
                userId -> SEOUL,
                java.time.Clock.fixed(java.time.Instant.parse("2026-09-27T03:00:00Z"), java.time.ZoneOffset.UTC),
                sharing.access(),
                sharing.update(),
                sharing.edit(),
                sharing.courseEditor());

        assertThat(sundayMutator.occurrenceFor(referring("2026-10-05", "2026-10-13"), weekly.id()))
                .as("기간 안 첫 회차 — 10/5는 지웠으니 10/12")
                .contains(MONDAY.plusDays(14));
        assertThat(sundayMutator.occurrenceFor(referring("2026-10-06", "2026-10-08"), weekly.id()))
                .as("기간 안에 없으면 지금 이후 다음 회차")
                .contains(MONDAY);
        assertThat(sundayMutator.occurrenceFor(referring(null, null), weekly.id()))
                .contains(MONDAY);
        Schedule once = schedules.given(Schedule.create(USER_ID, input(ScheduleRecurrence.NONE, false)));
        assertThat(sundayMutator.occurrenceFor(referring(null, null), once.id()))
                .isEmpty();
    }

    private static ScheduleProposal referring(String from, String to) {
        com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference reference =
                new com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference(
                        com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope.ONE,
                        "회의",
                        from == null ? null : OffsetDateTime.parse(from + "T00:00:00+09:00"),
                        to == null ? null : OffsetDateTime.parse(to + "T00:00:00+09:00"),
                        null,
                        null);
        return proposal(ProposalType.CANCEL, draft(null, null, null, null, null))
                .withTargetSearch(new com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch(
                        reference, null, null, List.of(), false, null, java.util.Map.of()));
    }

    private ScheduleOccurrences occurrences(Schedule schedule) {
        return ScheduleOccurrences.of(
                schedules.findByIdAndUserId(schedule.id(), USER_ID).orElseThrow(), SEOUL, overrides.of(schedule.id()));
    }

    private static Occurrence at(LocalDate date) {
        return new Occurrence(true, date);
    }

    private Schedule weekly(boolean allDay) {
        return schedules.given(Schedule.create(USER_ID, input(ScheduleRecurrence.WEEKLY, allDay)));
    }

    private static NewSchedule input(ScheduleRecurrence recurrence, boolean allDay) {
        OffsetDateTime start = allDay
                ? OffsetDateTime.parse("2026-09-21T00:00:00+09:00")
                : OffsetDateTime.parse("2026-09-21T10:00:00+09:00");
        return new NewSchedule(
                "주간 회의",
                null,
                start,
                allDay ? start.plusDays(1) : start.plusHours(1),
                allDay,
                "Asia/Seoul",
                "회의실 A",
                null,
                null,
                List.of(),
                recurrence,
                null);
    }

    private static ScheduleDraft draft(
            LocalTime timeOfDay, Integer dayShift, Integer minuteShift, String newTitle, UUID categoryId) {
        return new ScheduleDraft(
                "회의",
                null,
                null,
                dayShift,
                timeOfDay,
                null,
                null,
                null,
                null,
                categoryId,
                DraftCategoryKind.PLAIN,
                DraftRecurrence.NONE,
                null,
                null,
                null,
                minuteShift,
                newTitle,
                null);
    }

    private static ScheduleProposal proposal(ProposalType type, ScheduleDraft draft) {
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        type,
                        List.of(),
                        List.of(),
                        null,
                        0.9,
                        false,
                        "이번 주 회의만",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }
}
