package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleEndAtRequiredException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 변경 제안을 대상에 얹으면 <b>무엇이 되는지</b> — 저장하지 않고 계산한다. 제안 응답의 {@code targetAfter}가 이것이다: 카드가 스스로
 * 계산하던 "바뀐 뒤"가 서버의 반영과 네 군데에서 어긋났다(끝·종일을 안 보임, 시간대, 종일 풀기 + 분 이동, 여정 접기 — 2026-09-29 기획
 * ⓐ). 그래서 <b>반영과 같은 길</b>을 탄다: 적을 값은 {@link ProposalScheduleChange}가 만들고, 계열은 저장과 같이
 * {@link Schedule#applying} → 여정 접기({@link ItineraryCategories#shaped}) → 회차 예외 정리({@link OccurrenceOverrides#reconciled}),
 * 이번 회차만은 {@link ScheduleOccurrences#revision}이다. 날은 소유자의 시간대(회차 키를 세는 곳)로 센다.
 *
 * <p>반영할 수 없으면 시각 대신 그 까닭({@link Issue})을 싣는다. 목록 응답이 쓰는 자리라 <b>던지지 않는다</b>.
 */
@RequiredArgsConstructor
public class ProposalChangePreview {

    private final ItineraryCategories itineraries;

    /**
     * 한 대상의 바뀐 뒤. 반복이 아니면 범위 없는 하나, 반복이면 모든 회차({@code ALL})와 이번 회차만({@code THIS}) 둘이다 — 수락
     * 본문의 {@code occurrenceScope}가 고르는 두 길이다. 가리킨 회차를 모르면 {@code THIS}는 없다.
     *
     * <p>시각을 바꾸지 않는 변경(이름·장소만)은 비어 있다. 종류만 바꾸는 변경은 여정 종류로 옮겨 시각이 접힐 때만 계열 하나를 싣는다.
     *
     * @param zone 소유자의 시간대 — 회차 키를 세는 날
     * @param pointed 반복 계열에서 가리킨 회차의 원래 날짜(찾을 때 고정한 것, 없으면 카드에 보이는 회차)
     */
    public List<After> of(
            ScheduleDraft draft, Schedule schedule, OccurrenceOverrides overrides, ZoneId zone, LocalDate pointed) {
        boolean recurring = schedule.recurrence() != ScheduleRecurrence.NONE;
        if (!draft.touchesTime()) {
            if (draft.categoryId() == null) {
                return List.of();
            }
            After folded = series(draft, schedule, overrides, zone, recurring ? pointed : null, recurring);
            return foldsTimes(folded, schedule, overrides, zone, pointed) ? List.of(folded) : List.of();
        }
        if (!recurring) {
            return List.of(series(draft, schedule, overrides, zone, null, false));
        }
        List<After> both = new ArrayList<>();
        both.add(series(draft, schedule, overrides, zone, pointed, true));
        if (pointed != null) {
            both.add(thisOccurrence(draft, schedule, overrides, zone, pointed));
        }
        return both;
    }

    /**
     * 계열에 반영한 뒤. 반복 계열이면 <b>가리킨 회차가 바뀐 계열에서 어떤 모습인지</b>다(카드는 그 회차를 보여 준다) — 계열을 날짜째
     * 옮겼으면 그 회차의 키도 옮겨 가고(결정 9), 따로 옮긴 회차는 제자리다(결정 10). 가리킨 회차가 없으면 계열의 첫 회차다.
     */
    private After series(
            ScheduleDraft draft,
            Schedule schedule,
            OccurrenceOverrides overrides,
            ZoneId zone,
            LocalDate pointed,
            boolean recurring) {
        OccurrenceScope scope = recurring ? OccurrenceScope.ALL : null;
        Schedule after;
        try {
            after = itineraries.shaped(
                    schedule.userId(),
                    schedule.applying(new ProposalScheduleChange(schedule, draft).seriesUpdate(zone)));
        } catch (DomainException refused) {
            return After.refused(schedule.id(), scope, pointed, Issue.of(refused));
        }
        if (!recurring || pointed == null || after.recurrence() == ScheduleRecurrence.NONE) {
            return After.of(schedule.id(), scope, pointed, after.startAt(), after.endAt(), after.allDay());
        }
        OccurrenceOverrides kept = overrides.reconciled(schedule, after, zone);
        long days = OccurrenceOverrides.sameRule(schedule, after)
                ? 0
                : OccurrenceOverrides.seriesDayShift(schedule, after, zone);
        return ScheduleOccurrences.of(after, zone, kept)
                .occurrenceOn(pointed.plusDays(days))
                .map(occurrence -> After.of(
                        schedule.id(), scope, pointed, occurrence.startAt(), occurrence.endAt(), occurrence.allDay()))
                .orElseGet(() -> After.refused(schedule.id(), scope, pointed, Issue.OCCURRENCE_GONE));
    }

    /** 이번 회차만 반영한 뒤 — 반영({@code ProposalScheduleMutator#update(…, Occurrence)})과 같은 차례다. */
    private After thisOccurrence(
            ScheduleDraft draft, Schedule schedule, OccurrenceOverrides overrides, ZoneId zone, LocalDate pointed) {
        OccurrenceScope scope = OccurrenceScope.THIS;
        ScheduleOccurrences occurrences = ScheduleOccurrences.of(schedule, zone, overrides);
        Optional<ScheduleOccurrence> now = occurrences.occurrenceOn(pointed);
        if (now.isEmpty()) {
            return After.refused(schedule.id(), scope, pointed, Issue.OCCURRENCE_GONE);
        }
        try {
            ReviseOccurrence.Change change =
                    new ProposalScheduleChange(schedule, draft).occurrenceChange(now.get(), overrides.on(pointed));
            Optional<OccurrenceOverride> next = occurrences.revision(
                    pointed, change.startAt(), change.endAt(), change.allDay(), change.title(), change.location());
            next.ifPresent(occurrences::requireWithinReach);
            return ScheduleOccurrences.of(schedule, zone, overrides.replacing(pointed, next))
                    .occurrenceOn(pointed)
                    .map(occurrence -> After.of(
                            schedule.id(),
                            scope,
                            pointed,
                            occurrence.startAt(),
                            occurrence.endAt(),
                            occurrence.allDay()))
                    .orElseGet(() -> After.refused(schedule.id(), scope, pointed, Issue.OCCURRENCE_GONE));
        } catch (DomainException refused) {
            return After.refused(schedule.id(), scope, pointed, Issue.of(refused));
        }
    }

    /** 종류만 바꾼 변경이 시각을 바꾸는가(여정 종류로 옮겨 하루 종일로 접힘). */
    private static boolean foldsTimes(
            After folded, Schedule schedule, OccurrenceOverrides overrides, ZoneId zone, LocalDate pointed) {
        if (folded.issue() != null) {
            return false;
        }
        OffsetDateTime startAt = schedule.startAt();
        OffsetDateTime endAt = schedule.endAt();
        boolean allDay = schedule.allDay();
        if (schedule.recurrence() != ScheduleRecurrence.NONE && pointed != null) {
            Optional<ScheduleOccurrence> now =
                    ScheduleOccurrences.of(schedule, zone, overrides).occurrenceOn(pointed);
            if (now.isPresent()) {
                startAt = now.get().startAt();
                endAt = now.get().endAt();
                allDay = now.get().allDay();
            }
        }
        return folded.allDay() != allDay
                || !sameInstant(folded.startAt(), startAt)
                || !sameInstant(folded.endAt(), endAt);
    }

    private static boolean sameInstant(OffsetDateTime left, OffsetDateTime right) {
        return left == null ? right == null : right != null && left.isEqual(right);
    }

    /**
     * 대상 하나가 한 범위로 반영된 뒤의 모습.
     *
     * @param occurrenceScope 반복이면 {@code ALL}(모든 회차) 또는 {@code THIS}(이번 회차만), 반복이 아니면 비어 있다
     * @param occurrenceDate 반복이면 이 모습이 가리키는 회차의 <b>원래 날짜(바뀌기 전)</b> — 응답의 {@code occurrenceDate}·후보의
     *     {@code occurrenceDate}와 같은 키다
     * @param issue 반영할 수 없거나 그 회차가 남지 않으면 그 까닭. 그때 시각은 비어 있다
     */
    public record After(
            UUID scheduleId,
            OccurrenceScope occurrenceScope,
            LocalDate occurrenceDate,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            Issue issue) {

        static After of(
                UUID scheduleId,
                OccurrenceScope scope,
                LocalDate date,
                OffsetDateTime startAt,
                OffsetDateTime endAt,
                boolean allDay) {
            return new After(scheduleId, scope, date, startAt, endAt, allDay, null);
        }

        static After refused(UUID scheduleId, OccurrenceScope scope, LocalDate date, Issue issue) {
            return new After(scheduleId, scope, date, null, null, null, issue);
        }
    }

    /** 바뀐 뒤를 보일 수 없는 까닭. */
    public enum Issue {

        /** 종일 일정에 분 이동만 왔다 — 수락하면 이 대상은 반영되지 않는다({@code ALL_DAY_TIME_SHIFT}). */
        ALL_DAY_TIME_SHIFT,

        /** 끝이 시작보다 앞선다 — 수락하면 이 대상은 반영되지 않는다. */
        END_BEFORE_START,

        /**
         * 그 회차가 없다. 이번 회차만이면 그사이 지워졌거나 더는 회차가 아니라 반영되지 않고, 모든 회차면 바뀐 계열에 그 회차가 남지
         * 않는다(예: 매일 계열의 시작을 뒤로 옮김).
         */
        OCCURRENCE_GONE,

        /** 그 밖의 까닭으로 반영되지 않는다(이 회차만 1년 넘게 옮김 등). */
        NOT_APPLICABLE;

        static Issue of(DomainException refused) {
            if (refused instanceof AllDayTimeShiftException) {
                return ALL_DAY_TIME_SHIFT;
            }
            if (refused instanceof InvalidScheduleTimeRangeException
                    || refused instanceof ScheduleEndAtRequiredException) {
                return END_BEFORE_START;
            }
            return NOT_APPLICABLE;
        }
    }
}
