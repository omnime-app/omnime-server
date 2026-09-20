package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.Clock;
import java.time.Instant;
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
    /** 한 계정을 다시 맞추기까지의 간격. 요금제마다 다르다. */
    private final CalendarImportCadence cadence;
    /** 한 회차가 부르는 제공자 계정 수의 상한. 넘친 것은 다음 회차가 오래된 순으로 집는다. */
    private final int batchSize;

    private final Clock clock;

    /** 실제로 맞춘 계정 수. */
    public int syncDue() {
        Instant now = clock.instant();
        List<CalendarAccount> candidates = accounts.findDue(now.minus(cadence.shortestInterval()), batchSize);
        int synced = 0;
        for (CalendarAccount account : candidates) {
            if (isDue(account, now) && syncOne(account)) {
                synced++;
            }
        }
        return synced;
    }

    /**
     * 질의는 가장 짧은 간격으로 걸러 온다. 무료 요금제 계정은 그 사이에도 후보로 올라오므로 여기서 한 번
     * 더 가른다. 후보는 오래 맞추지 않은 순이라 걸러지는 쪽은 언제나 뒤쪽이고, 급한 계정이 밀리지 않는다.
     */
    private boolean isDue(CalendarAccount account, Instant now) {
        if (account.lastSyncedAt() == null) {
            return true;
        }
        return account.lastSyncedAt().isBefore(now.minus(cadence.intervalFor(account.userId())));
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
