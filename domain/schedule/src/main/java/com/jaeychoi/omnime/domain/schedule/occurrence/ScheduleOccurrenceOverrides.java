package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 반복 계열의 회차 예외({@link OccurrenceOverride})를 두는 곳.
 *
 * <p>계열 저장({@code ScheduleRepository.save/update})은 회차를 정하는 칸이 바뀌면 같은 트랜잭션에서 예외를 새 규칙에
 * 맞춰 정리한다({@link OccurrenceOverrides#reconciled}). 쓰는 길이 넷(앱 수정·AI 변경·종류 성격 바꾸기·앞으로 전부)이라
 * 유스케이스마다 부르게 하면 한 곳을 빠뜨린다 — 그래서 저장소가 한다.
 */
public interface ScheduleOccurrenceOverrides {

    /** 여러 계열의 예외를 한 번에. 예외가 없는 계열은 키가 없다. 목록 한 번이 N+1이 되지 않게 조회 하나로 읽는다. */
    Map<UUID, OccurrenceOverrides> of(Collection<UUID> scheduleIds);

    default OccurrenceOverrides of(UUID scheduleId) {
        return of(List.of(scheduleId)).getOrDefault(scheduleId, OccurrenceOverrides.none());
    }

    /**
     * 완료 기록에 적을 회차 키. 옛 앱은 옮긴 회차를 옮긴 날짜로 체크하므로 원래 날짜로 맞춘다
     * ({@link ScheduleOccurrences#completionKeyFor}). 반복이 아니거나 예외가 없으면 받은 그대로다 — 그때는 예외를 읽지 않는다.
     */
    default LocalDate completionKey(Schedule schedule, ZoneId zone, LocalDate received) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            return received;
        }
        OccurrenceOverrides overrides = of(schedule.id());
        return overrides.isEmpty()
                ? received
                : ScheduleOccurrences.of(schedule, zone, overrides).completionKeyFor(received);
    }

    /**
     * 날짜를 말하지 않은 요청이 가리키는 "지금 회차"의 원래 날짜 — {@code today}를 포함해 그 뒤로 시작하는 첫 회차(지운 회차는
     * 건너뛴다), 계열이 끝났으면 가장 최근 회차, 그것도 없으면 첫날이다({@link ScheduleOccurrences#current}). 옛 앱이 날짜
     * 없이 보내는 하위 작업 체크가 이 회차에 적힌다(2026-09-25 결정 Q-C).
     */
    default LocalDate currentKey(Schedule schedule, ZoneId zone, LocalDate today) {
        return ScheduleOccurrences.of(schedule, zone, of(schedule.id()))
                .current(today)
                .map(ScheduleOccurrence::originalDate)
                .orElseGet(() -> schedule.startAt().atZoneSameInstant(zone).toLocalDate());
    }

    /**
     * 이 사용자의 일정 하나에서 한 날짜의 예외를 <b>읽고 정하고 쓴다</b> — 한 트랜잭션이다. 일정이 없거나 남의 것이면 빈
     * 값이다.
     *
     * <p>쓰면 부모 일정의 {@code version}을 올리고 {@code updated_at}을 바꾼다 — 읽은 버전일 때만. 계열 수정(규칙을 읽고
     * 예외를 정리)과 회차 수정(규칙을 읽고 날짜를 검사)이 엇갈리면 정리가 못 본 예외가 고아로 남으므로 버전 하나로 둘을
     * 줄 세운다. 진 쪽은 낙관적 잠금 실패(409)를 받는다. "그거·방금 고친 일정"과 앱 동기화도 이 일정이 바뀐 것을 안다.
     *
     * <p>{@code revision}이 돌려준 값이 지금과 같으면 아무것도 쓰지 않는다(버전도 그대로). {@code revision}이 던진 도메인
     * 예외는 그대로 올라간다.
     */
    Optional<Written> write(UUID scheduleId, UUID userId, LocalDate date, Revision revision);

    /** 그 날짜의 예외를 어떻게 둘지. 빈 값이면 예외를 없앤다(원래대로). 읽은 일정과 그 계열의 예외 전부를 받는다. */
    @FunctionalInterface
    interface Revision {

        Optional<OccurrenceOverride> next(Schedule schedule, OccurrenceOverrides current);
    }

    /**
     * 쓴 뒤의 모습.
     *
     * @param schedule 계열(쓰기 전에 읽은 값 — 예외 쓰기는 계열의 칸을 바꾸지 않는다)
     * @param previous 쓰기 전 그 날짜의 예외. 되돌리기 사본의 재료다
     * @param overrides 쓴 뒤 계열의 예외 전부
     */
    record Written(Schedule schedule, Optional<OccurrenceOverride> previous, OccurrenceOverrides overrides) {}
}
