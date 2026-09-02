package com.jaeychoi.omnime.app.api.worker;

import java.time.Clock;
import java.time.Year;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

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
    private final HolidayProperties properties;

    /** 이 저장소에는 {@code Clock} 빈이 없다. 시각을 쓰는 자리마다 각자 시스템 시계를 든다. */
    private final Clock clock = Clock.systemUTC();

    /**
     * 올해부터 앞으로 몇 해까지를 한 회차에 집는다. 올해만 받으면 12월에 다음 해 달력을 넘겨 보는
     * 순간 1월이 빈다.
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
                log.warn("holiday sync for {} failed: {}", year, failure.toString(), failure);
            }
        }
    }
}
