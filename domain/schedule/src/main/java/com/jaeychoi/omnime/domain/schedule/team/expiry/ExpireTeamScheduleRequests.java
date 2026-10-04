package com.jaeychoi.omnime.domain.schedule.team.expiry;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceMoveTooFarException;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.RequiredArgsConstructor;

/**
 * 답 없이 그 시각이 지난 모임 일정 응답을 닫는다(EXPIRED, 설계 8절). 알림은 없다.
 *
 * <ul>
 *   <li>참여 요청 — 일정(반복이면 첫 회차)이 시작했다. 그 사람은 "참여 못함 · 응답하지 않았어요"가 된다.
 *   <li>참여 신청 — 일정이 다 지났다(남은 회차가 없다).
 *   <li>다시 묻기 — 그 시각이 지났다. 계열이면 바뀐 뒤 첫 회차(다시 물은 때 뒤에 시작하는 첫 회차), 회차면 그 회차의 시작이다. 멤버는
 *       그대로라 참여로 남는다.
 * </ul>
 *
 * <p>회차는 일정 자신의 시간대로 펼치고 회차 예외를 따른다(옮긴 회차는 옮긴 시각). 닫기는 아직 기다리는 줄일 때만 된다 — 그사이 답한
 * 사람의 답을 덮지 않는다.
 */
@RequiredArgsConstructor
public class ExpireTeamScheduleRequests {

    private final TeamScheduleRecords records;
    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final Clock clock;

    /**
     * 갈래마다 기다리는 줄을 {@code batchSize}개씩 끝까지 훑어 닫을 것을 닫는다.
     *
     * @return 닫은 줄 수
     */
    public int expireDue(int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be positive");
        }
        Instant now = clock.instant();
        Map<UUID, Optional<Expansion>> seen = new HashMap<>();
        int expired = 0;
        for (TeamRequestKind kind : TeamRequestKind.values()) {
            UUID after = null;
            while (true) {
                List<TeamScheduleRequest> page =
                        records.pendingStartedBy(kind, candidatesBy(kind, now), after, batchSize);
                for (TeamScheduleRequest request : page) {
                    Optional<Expansion> expansion = seen.computeIfAbsent(request.scheduleId(), this::expansionOf);
                    if (expansion.map(found -> found.due(request, now)).orElse(true)
                            && records.expire(request.id(), now)) {
                        expired++;
                    }
                }
                if (page.size() < batchSize) {
                    break;
                }
                after = page.getLast().id();
            }
        }
        return expired;
    }

    /**
     * 후보를 고를 시작의 끝. 회차는 원래 날짜에서 {@value OccurrenceMoveTooFarException#MAX_DAYS}일까지 앞당길 수 있어, 첫 회차(참여
     * 요청)나 그 회차(다시 묻기)의 실제 시작이 저장된 시작보다 그만큼 이를 수 있다 — 그만큼 넓혀 고르고, 닫을지는 회차 예외를 따라 펼친
     * 실제 시작으로 정한다. 참여 신청은 일정이 다 지나야 닫으므로 시작이 지난 것만 본다.
     */
    private static Instant candidatesBy(TeamRequestKind kind, Instant now) {
        return kind == TeamRequestKind.APPLY ? now : now.plus(Duration.ofDays(OccurrenceMoveTooFarException.MAX_DAYS));
    }

    private Optional<Expansion> expansionOf(UUID scheduleId) {
        return records.teamOf(scheduleId)
                .flatMap(team -> schedules.findByIdAndUserId(scheduleId, team.ownerId()))
                .map(schedule -> new Expansion(
                        schedule,
                        ScheduleOccurrences.of(
                                schedule,
                                schedule.timezone(),
                                schedule.recurrence() == ScheduleRecurrence.NONE
                                        ? OccurrenceOverrides.none()
                                        : overrides.of(scheduleId))));
    }

    /** 일정 하나의 회차 — 줄마다 닫을 때인지 본다. */
    private record Expansion(Schedule schedule, ScheduleOccurrences occurrences) {

        boolean due(TeamScheduleRequest request, Instant now) {
            OffsetDateTime at = now.atOffset(ZoneOffset.UTC);
            return switch (request.kind()) {
                case INVITE -> firstStart().map(start -> !start.isAfter(now)).orElse(true);
                case APPLY -> !occurrences.anyWithin(at, null);
                case RECONFIRM -> reconfirmStart(request)
                        .map(start -> !start.isAfter(now))
                        .orElse(true);
            };
        }

        /** 첫 회차의 실제 시작 — 회차 예외를 따른다(앞당겼으면 앞당긴 시각, 첫 회차를 지웠으면 그다음 회차). */
        private Optional<Instant> firstStart() {
            if (schedule.recurrence() == ScheduleRecurrence.NONE) {
                return Optional.ofNullable(schedule.startAt()).map(OffsetDateTime::toInstant);
            }
            OffsetDateTime first = schedule.startAt();
            OffsetDateTime from = first.minusDays(OccurrenceMoveTooFarException.MAX_DAYS + 1L);
            return occurrences
                    .firstWithin(from, null)
                    .map(occurrence -> occurrence.startAt().toInstant());
        }

        /** 계열이면 다시 물은 때 뒤에 시작하는 첫 회차, 회차면 그 회차의 시작. 없으면 비어 있다(닫는다). */
        private Optional<Instant> reconfirmStart(TeamScheduleRequest request) {
            if (request.occurrenceDate() != null) {
                return startOf(request.occurrenceDate());
            }
            Instant asked = request.createdAt();
            return occurrences.within(asked.atOffset(ZoneOffset.UTC), null).stream()
                    .map(occurrence -> occurrence.startAt().toInstant())
                    .filter(start -> !start.isBefore(asked))
                    .findFirst();
        }

        /** 원래 날짜가 그날인 회차의 시작 — 지금 모습(옮긴 시각), 지운 회차면 원래 시각. */
        private Optional<Instant> startOf(LocalDate date) {
            return occurrences
                    .occurrenceOn(date)
                    .or(() -> occurrences.original(date))
                    .map(ScheduleOccurrence::startAt)
                    .map(OffsetDateTime::toInstant);
        }
    }
}
