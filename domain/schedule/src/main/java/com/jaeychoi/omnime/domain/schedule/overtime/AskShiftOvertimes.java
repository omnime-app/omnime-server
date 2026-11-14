package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.ScheduleShifts;
import com.jaeychoi.omnime.domain.schedule.team.ShiftBadge;
import com.jaeychoi.omnime.support.common.InTransaction;

import lombok.extern.slf4j.Slf4j;

/**
 * 근무가 끝나는 시각에 "연장 근무를 했나요?"를 근무마다 한 번 묻는다(연장 기획 4-1, Q1·Q3). 정기 작업({@code ShiftOvertimeAskWorker})이
 * 1분마다 부른다.
 *
 * <ul>
 *   <li>누구에게: 근무 일정의 주인 — 개인 근무는 주인, 모임 근무는 배정된 멤버(배정 한 칸 = 그 멤버의 일정).
 *   <li>언제: 실제 끝이 지난 뒤 처음 도는 회차. 실제 끝은 근무 끝, 근무가 끝나기 전에 연장 예정(근무 종료 후)을 남겼으면 그 예정이 끝나는
 *       시각이다 — "예정대로 근무했나요?"는 예정이 끝난 뒤에 묻는다. {@code lookback}보다 오래전에 끝난 근무는 묻지 않는다(서버가 오래 멈췄다
 *       돌아와도 지난 근무 알림을 몰아 보내지 않는다).
 *   <li>보내지 않는 것: 지운 근무, 지난날로 옮기거나 나중에 적은 근무, 이미 연장을 기록한 근무, 이미 묻거나 답한 근무
 *       ({@link ShiftOvertimeAsks#endedBetween}). 설정을 끈 사람은 보내는 입구({@code SendPushNotification})가 거른다.
 * </ul>
 *
 * <p><b>같은 알림은 두 번 가지 않는다.</b> 보내기 전에 {@link ShiftOvertimeAsks#claim}이 근무 × 사람 줄을 넣은 쪽만 보낸다 — 회차 잠금
 * 없이 여러 대가 함께 돌아도, 회차가 다시 돌아도 줄이 막는다. 발송 원장의 열쇠({@code shift_overtime_ask:{일정}})가 둘째 겹이다.
 *
 * <p><b>줄과 발송 기록은 한 트랜잭션이다.</b> 줄만 커밋되고 서버가 죽으면 다시 묻지도 다시 보내지도 않는 흔적 없는 누락이 된다. 함께
 * 커밋된 발송 기록은 보내다 실패하거나 커밋 뒤 보내기 전에 죽어도 다시 보낸다(2026-11-14 at-least-once). 이 작업이 다시 묻는 일은 여전히
 * 없다 — 다시 보내기는 발송 기록이 한다.
 */
@Slf4j
public class AskShiftOvertimes {

    private final ShiftOvertimeAsks asks;
    private final ScheduleShifts shifts;
    private final ShiftOvertimeEvents events;
    private final Clock clock;
    private final Duration lookback;
    private final InTransaction inTransaction;

    public AskShiftOvertimes(
            ShiftOvertimeAsks asks, ScheduleShifts shifts, ShiftOvertimeEvents events, Clock clock, Duration lookback) {
        this(asks, shifts, events, clock, lookback, InTransaction.NONE);
    }

    public AskShiftOvertimes(
            ShiftOvertimeAsks asks,
            ScheduleShifts shifts,
            ShiftOvertimeEvents events,
            Clock clock,
            Duration lookback,
            InTransaction inTransaction) {
        if (lookback.isNegative() || lookback.isZero()) {
            throw new IllegalArgumentException("lookback must be positive");
        }
        this.asks = asks;
        this.shifts = shifts;
        this.events = events;
        this.clock = clock;
        this.lookback = lookback;
        this.inTransaction = inTransaction;
    }

    /** @return 물은 근무 수 */
    public int askDue(int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be positive");
        }
        Instant now = clock.instant();
        Instant since = now.minus(lookback);
        int asked = 0;
        UUID after = null;
        while (true) {
            List<ShiftEnded> page = asks.endedBetween(since, now, after, batchSize);
            for (ShiftEnded ended : page) {
                if (askOne(ended, now)) {
                    asked++;
                }
            }
            if (page.size() < batchSize) {
                return asked;
            }
            after = page.getLast().scheduleId();
        }
    }

    private boolean askOne(ShiftEnded ended, Instant now) {
        try {
            return inTransaction.call(() -> {
                if (!asks.claim(ended.scheduleId(), ended.userId(), now)) {
                    return false;
                }
                events.asked(new ShiftOvertimeAsk(ended.scheduleId(), ended.userId(), nameOf(ended), ended.planned()));
                return true;
            });
        } catch (RuntimeException failed) {
            // 한 근무의 실패가 다음 근무를 막지 않는다. 실패하면 줄과 발송 기록이 함께 되돌아가 다음 회차가 다시 묻는다.
            log.warn("shift overtime ask failed: schedule={}: {}", ended.scheduleId(), failed.toString());
            return false;
        }
    }

    private String nameOf(ShiftEnded ended) {
        if (!ended.teamShift()) {
            return ended.personalShiftName();
        }
        return Optional.ofNullable(
                        shifts.of(ended.userId(), List.of(ended.scheduleId())).get(ended.scheduleId()))
                .map(ShiftBadge::name)
                .orElse(null);
    }
}
