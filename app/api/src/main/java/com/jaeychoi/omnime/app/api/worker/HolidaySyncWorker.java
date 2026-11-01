package com.jaeychoi.omnime.app.api.worker;

import java.time.Clock;
import java.time.Year;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.holiday.BackfillHolidays;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.SyncHolidays;
import com.jaeychoi.omnime.infrastructure.holiday.HolidayProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 바깥 출처가 아는 공휴일을 주기적으로 우리 표에 반영한다. 사용자 요청 경로에 두지 않는 이유는 공휴일
 * 조회가 로그인한 모든 사용자가 달력을 열 때마다 부르는 자리이기 때문이다 — 거기서 외부 API를 부르면
 * 제공자의 일일 호출 한도를 하루 만에 태운다.
 *
 * <p>{@code @EnableScheduling}은 {@link InterpretationWorker}에 이미 붙어 있다. 켜고 끄는 스위치도
 * 다른 워커와 같은 {@code omnime.worker.enabled}다.
 *
 * <p>큐가 없다. 할 일을 정하는 것은 시각뿐이라 이번 회차가 통째로 실패해도 다음 회차가 같은 해를 다시
 * 집는다. 저장이 지우지 않는 upsert라 몇 번을 돌려도 행이 늘지 않는다.
 *
 * <p><b>이 서버는 단일 인스턴스로 뜨고 분산 락이 없다.</b> 여러 대로 늘리면 이 작업이 인스턴스 수만큼
 * 겹쳐 돌지만, 여기서는 같은 값을 다시 쓰는 것뿐이라 해가 없다 — {@link IntegrationTokenTouchWorker}와
 * 달리 겹침이 상태를 망가뜨리지 않는다. 늘리는 날 아낄 것은 정확성이 아니라 외부 호출 수다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class HolidaySyncWorker {

    private final SyncHolidays syncHolidays;
    private final BackfillHolidays backfillHolidays;
    private final HolidayProperties properties;

    /** 이 저장소에는 {@code Clock} 빈이 없다. 시각을 쓰는 자리마다 각자 시스템 시계를 든다. */
    private final Clock clock = Clock.systemUTC();

    /**
     * <b>갱신.</b> 올해부터 앞으로 몇 해까지를 커버리지와 무관하게 매 회차 다시 받는다. 이미 확인한
     * 해를 또 묻는 이유는 임시공휴일과 선거일이 국무회의가 정하는 날 갑자기 생기기 때문이다 — 지난
     * 해는 바뀌지 않지만 올해는 바뀐다.
     *
     * <p>{@code RuntimeException}만 잡으면 {@code Error} 하나에 이 자리가 죽는다. 스케줄러는 예외를
     * 삼키고 다음 회차를 돌리지만, 무엇이 어디서 멈췄는지는 우리가 남겨야 한다.
     */
    @Scheduled(fixedDelayString = "${holiday.sync.interval}")
    void syncUpcomingYears() {
        int thisYear = Year.now(clock).getValue();
        for (int year = thisYear; year <= thisYear + properties.sync().yearsAhead(); year++) {
            try {
                syncHolidays.sync(HolidayCountry.KR, year);
            } catch (Throwable failure) {
                if (failure instanceof VirtualMachineError fatal) {
                    throw fatal;
                }
                // 한 해가 실패해도 나머지 해는 시도한다. 다음 회차가 이 해를 다시 집는다.
                WorkerRun.failed(failure);
                log.warn("holiday sync for {} failed: {}", year, failure.toString(), failure);
            }
        }
    }

    /**
     * <b>백필.</b> 아직 물어보지 않은 해를 채운다. 갱신과 나누어 두는 이유는 두 작업이 묻는 기준이
     * 다르기 때문이다 — 갱신은 "바뀔 수 있는 해"를 묻고, 백필은 "아직 모르는 해"를 묻는다.
     *
     * <p>첫 회차만 무겁다. 창이 31년이고 그중 출처가 아는 만큼을 한 번에 받은 뒤로는, 뒤집힐 수 있는
     * 미래의 모름 몇 해만 다시 묻는다. 한도는 개발계정 10,000회/일이다.
     */
    @Scheduled(fixedDelayString = "${holiday.sync.interval}")
    void backfillMissingYears() {
        try {
            backfillHolidays.fill(HolidayCountry.KR);
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("holiday backfill failed: {}", failure.toString(), failure);
        }
    }
}
