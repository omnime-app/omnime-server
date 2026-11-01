package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

/**
 * 완료를 체크에서 읽는다(재설계 PR-E 3-2 — 완료 기록과 사람마다 체크를 {@code schedule_checks} 한 표로 합쳤다).
 *
 * <ul>
 *   <li><b>혼자 하는 일정</b>(할 일·혼자 하는 챌린지·기본 일정, 공유 할 일 포함): 그 회차에 체크가 하나라도 있으면 완료다 — 완료는 주인의 체크 한
 *       줄로 적는다({@link TogetherLedger#checkAsOwner}).
 *   <li><b>함께하는 챌린지</b>(주인 종류의 성격이 챌린지이고 체크할 수 있는 자리로 함께한 사람이 있었다): 그 회차에 셀 사람이 모두 체크했으면
 *       완료다 — 적지 않고 체크·참여 기간·회차별 빠짐에서 센다({@link TogetherChallenges#completeOn}). 예전에는 그 결과를 완료 기록에 다시 적었다.
 * </ul>
 *
 * <p>읽기는 목록 하나에 체크 한 번이고, 함께하는 챌린지가 섞였을 때만 성격·기간·일정·빠짐을 한 번씩 더 읽는다.
 */
public class CheckedCompletions implements ScheduleCompletions {

    private final TogetherLedger ledger;
    private final ScheduleMembers members;
    /** 일정을 id로(주인과 상관없이) — 회차 창을 셀 일정. 보통 {@link JoinedScheduleQueries#findAllByIdIn}이다. */
    private final Function<Collection<UUID>, List<Schedule>> schedules;

    private final TeamScheduleRecords teamRecords;

    public CheckedCompletions(
            TogetherLedger ledger,
            ScheduleMembers members,
            Function<Collection<UUID>, List<Schedule>> schedules,
            TeamScheduleRecords teamRecords) {
        this.ledger = ledger;
        this.members = members;
        this.schedules = schedules;
        this.teamRecords = teamRecords;
    }

    @Override
    public void complete(UUID scheduleId, LocalDate occurredOn, Instant completedAt) {
        ledger.checkAsOwner(scheduleId, occurredOn, completedAt);
    }

    @Override
    public void uncomplete(UUID scheduleId, LocalDate occurredOn) {
        ledger.uncheckAll(scheduleId, occurredOn);
    }

    @Override
    public Map<UUID, List<LocalDate>> datesIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to) {
        return scheduleIds.isEmpty() ? Map.of() : completedDates(ledger.checksIn(scheduleIds, from, to));
    }

    @Override
    public List<LocalDate> datesSince(UUID scheduleId, LocalDate from) {
        return completedDates(ledger.checksSince(List.of(scheduleId), from)).getOrDefault(scheduleId, List.of());
    }

    @Override
    public long countFor(UUID scheduleId) {
        return completedDates(ledger.checksSince(List.of(scheduleId), null))
                .getOrDefault(scheduleId, List.of())
                .size();
    }

    @Override
    public Set<UUID> completedAmong(Collection<UUID> scheduleIds) {
        Set<UUID> checked = ledger.checkedAmong(scheduleIds);
        if (checked.isEmpty()) {
            return Set.of();
        }
        Set<UUID> together = togetherAmong(checked).keySet();
        Set<UUID> completed = new HashSet<>(checked);
        completed.removeAll(together);
        if (!together.isEmpty()) {
            completed.addAll(completedDates(ledger.checksSince(together, null)).keySet());
        }
        return completed;
    }

    /** 체크에서 완료한 날을 일정마다 이른 순으로. 완료한 날이 없는 일정은 빠진다. */
    private Map<UUID, List<LocalDate>> completedDates(Map<UUID, Map<LocalDate, List<UUID>>> checks) {
        Map<UUID, List<LocalDate>> completed = new HashMap<>();
        if (checks.isEmpty()) {
            return completed;
        }
        Map<UUID, List<CheckPeriod>> together = togetherAmong(checks.keySet());
        Map<UUID, Schedule> loaded = together.isEmpty()
                ? Map.of()
                : schedules.apply(together.keySet()).stream()
                        .collect(Collectors.toMap(Schedule::id, Function.identity()));
        Map<UUID, Map<LocalDate, Set<UUID>>> skips =
                together.isEmpty() ? Map.of() : teamRecords.skipsFor(together.keySet());
        checks.forEach((scheduleId, byDate) -> {
            List<LocalDate> dates = new ArrayList<>();
            List<CheckPeriod> periods = together.get(scheduleId);
            if (periods == null) {
                byDate.forEach((date, checkers) -> {
                    if (!checkers.isEmpty()) {
                        dates.add(date);
                    }
                });
            } else {
                Schedule schedule = loaded.get(scheduleId);
                if (schedule == null) {
                    // 숨은 모임의 일정 — 보이지 않는 일정의 완료는 셀 일이 없다.
                    return;
                }
                byDate.forEach((date, checkers) -> {
                    Set<UUID> skipped = skips.getOrDefault(scheduleId, Map.of()).getOrDefault(date, Set.of());
                    if (TogetherChallenges.completeOn(schedule, periods, date, skipped, checkers)) {
                        dates.add(date);
                    }
                });
            }
            if (!dates.isEmpty()) {
                dates.sort(null);
                completed.put(scheduleId, List.copyOf(dates));
            }
        });
        return completed;
    }

    /** 그중 함께하는 챌린지와 그 기간 — 주인 종류의 성격이 챌린지이고 함께한 사람이 한 번이라도 있었다({@link TogetherChallenges#isTogether}와 같다). */
    private Map<UUID, List<CheckPeriod>> togetherAmong(Collection<UUID> scheduleIds) {
        Map<UUID, String> types = members.ownerCategoryTypesOf(List.copyOf(scheduleIds));
        List<UUID> challenges = scheduleIds.stream()
                .filter(id -> TogetherChallenges.CHALLENGE.equals(types.get(id)))
                .toList();
        return challenges.isEmpty() ? Map.of() : ledger.periodsOf(challenges);
    }
}
