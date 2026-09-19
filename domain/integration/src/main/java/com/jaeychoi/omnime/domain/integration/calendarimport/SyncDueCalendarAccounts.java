package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 맞출 때가 된 가져오기 계정을 훑는다. 주기 워커가 부른다.
 *
 * <p>여러 대가 동시에 돌아도 된다. 계정 하나하나를 {@link SyncCalendarAccount}가 DB에서 집고 들어가므로
 * 같은 계정을 둘이 맞추지 않고, 서로 다른 계정은 나눠 맞춘다.
 */
@Slf4j
@RequiredArgsConstructor
public class SyncDueCalendarAccounts {

    private final CalendarAccountRepository accounts;
    private final SyncCalendarAccount sync;
    /** 한 계정을 다시 맞추기까지의 간격. 예약은 대개 하루 이상 앞서 잡혀 수십 분이면 충분하다. */
    private final Duration interval;
    /** 한 회차가 부르는 제공자 계정 수의 상한. 넘친 것은 다음 회차가 오래된 순으로 집는다. */
    private final int batchSize;

    private final Clock clock;

    /** 실제로 맞춘 계정 수. */
    public int syncDue() {
        List<CalendarAccount> due = accounts.findDue(clock.instant().minus(interval), batchSize);
        int synced = 0;
        for (CalendarAccount account : due) {
            if (syncOne(account)) {
                synced++;
            }
        }
        return synced;
    }

    /**
     * 한 계정의 실패가 나머지를 막으면 안 된다. {@code Error} 가운데 {@link VirtualMachineError}만 그대로
     * 올린다 — 힙이나 스택이 무너진 상태에서 더 도는 것은 의미가 없다.
     */
    private boolean syncOne(CalendarAccount account) {
        try {
            sync.sync(account);
            return true;
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            // 일시적 실패다. lastSyncedAt을 건드리지 않았으므로 다음 회차가 같은 계정을 다시 고른다.
            log.warn("calendar import sync failed: accountId={} reason={}", account.id(), failure.toString());
            return false;
        }
    }
}
