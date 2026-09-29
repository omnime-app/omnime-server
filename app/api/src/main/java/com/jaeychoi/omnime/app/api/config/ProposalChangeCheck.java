package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChangeUnclearReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetChangeCheck;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 정해진 대상에서 변경이 애매한지 — 제안을 만들 때 본다(2026-09-29 기획 "일정 변경 규칙 정하기" 결정 2·6·8·11·12·13). 대상을 읽는 길은
 * 반영({@link ProposalScheduleMutator})과 같고(볼 수 있는 일정, 소유자의 일정으로, 소유자 시간대로 회차를 센다), 반영한 뒤의 모습은
 * 미리 보기({@link ProposalChangePreview})가 센 것이다.
 *
 * <p>대상마다 걸린 까닭을 모아 {@link ChangeUnclearReason}의 선언 차례로 가장 앞의 것 하나를 돌려준다. 지워졌거나 볼 수 없는 대상은
 * 건너뛴다 — 반영하는 자리가 그 대상만 실패로 알린다.
 */
@RequiredArgsConstructor
final class ProposalChangeCheck implements TargetChangeCheck {

    private final ResolveScheduleAccess access;
    private final GetSchedule getSchedule;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final UserTimezoneResolver timezones;
    private final ProposalChangePreview preview;

    @Override
    public Optional<ChangeUnclearReason> unclearOf(
            UUID userId,
            ScheduleDraft change,
            List<UUID> targetIds,
            Map<UUID, TargetSnapshot> snapshots,
            OccurrenceScope said) {
        Set<ChangeUnclearReason> found = EnumSet.noneOf(ChangeUnclearReason.class);
        for (UUID targetId : targetIds) {
            readable(userId, targetId).ifPresent(schedule -> {
                TargetSnapshot snapshot = snapshots.get(targetId);
                found.addAll(reasonsFor(
                        userId, change, schedule, snapshot == null ? null : snapshot.occurrenceDate(), said));
            });
        }
        return found.stream().min(Comparator.naturalOrder());
    }

    private Optional<Schedule> readable(UUID userId, UUID targetId) {
        try {
            return getSchedule.findForUser(access.of(userId, targetId).ownerId(), targetId);
        } catch (ScheduleNotFoundException hidden) {
            return Optional.empty();
        }
    }

    private Set<ChangeUnclearReason> reasonsFor(
            UUID userId, ScheduleDraft change, Schedule schedule, LocalDate pointed, OccurrenceScope said) {
        Set<ChangeUnclearReason> reasons = EnumSet.noneOf(ChangeUnclearReason.class);
        ZoneId zone = timezones.timezoneOf(schedule.userId());
        OccurrenceOverrides overrides = occurrenceOverrides.of(schedule.id());
        boolean recurring = schedule.recurrence() != ScheduleRecurrence.NONE;
        // 함께 편집하는 사람의 수락은 종류를 적지 않는다 — 반영과 같게 센다.
        ScheduleDraft counted = schedule.userId().equals(userId) ? change : change.withCategory(null, null);
        List<ProposalChangePreview.After> after = preview.of(counted, schedule, overrides, zone, pointed);

        if (after.stream().anyMatch(one -> one.issue() == ProposalChangePreview.Issue.END_BEFORE_START)) {
            reasons.add(ChangeUnclearReason.END_BEFORE_START);
        }
        if (recurring && change.fixesADate() && said != OccurrenceScope.THIS) {
            reasons.add(ChangeUnclearReason.SERIES_DATE_FIXED);
        }
        if (recurring && pointed != null && said != OccurrenceScope.ALL) {
            after.stream()
                    .filter(one -> one.occurrenceScope() == OccurrenceScope.THIS && one.issue() == null)
                    .findFirst()
                    .filter(moved -> landsOnAnotherOccurrence(schedule, overrides, zone, pointed, moved))
                    .ifPresent(moved -> reasons.add(ChangeUnclearReason.OCCURRENCE_COLLIDES));
        }
        if (schedule.allDay() && change.unsetsAllDay(schedule.timezone())) {
            if (schedule.recurrence() == ScheduleRecurrence.YEARLY) {
                reasons.add(ChangeUnclearReason.ANNIVERSARY_TIME);
            } else if (change.unsetsAllDayWithoutATime()) {
                reasons.add(ChangeUnclearReason.NO_TIME_GIVEN);
            } else if (change.endAt() == null && spansDays(schedule)) {
                reasons.add(ChangeUnclearReason.MULTI_DAY_ALL_DAY_TIME);
            }
        }
        return reasons;
    }

    /** 이번 회차만 옮긴 날에 같은 계열의 다른 회차(원래 날짜가 다른 것)가 이미 있는가. 날은 소유자 시간대로 센다. */
    private static boolean landsOnAnotherOccurrence(
            Schedule schedule,
            OccurrenceOverrides overrides,
            ZoneId zone,
            LocalDate pointed,
            ProposalChangePreview.After moved) {
        LocalDate day = moved.startAt().atZoneSameInstant(zone).toLocalDate();
        return ScheduleOccurrences.of(schedule, zone, overrides)
                .within(
                        day.atStartOfDay(zone).toOffsetDateTime(),
                        day.plusDays(1).atStartOfDay(zone).toOffsetDateTime())
                .stream()
                .anyMatch(other -> !other.originalDate().equals(pointed)
                        && other.startAt().atZoneSameInstant(zone).toLocalDate().equals(day));
    }

    /** 하루(24시간)를 넘는 종일 일정인가 — 여러 날 종일. */
    private static boolean spansDays(Schedule schedule) {
        return schedule.startAt() != null
                && schedule.endAt() != null
                && Duration.between(schedule.startAt(), schedule.endAt()).compareTo(Duration.ofDays(1)) > 0;
    }
}
