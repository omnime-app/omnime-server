package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.time.Clock;
import java.util.Collection;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

import lombok.RequiredArgsConstructor;

/**
 * 캘린더 동기화를 끄며 서버 쪽을 동기화 전으로 되돌린다. 네 가지를 <b>한 트랜잭션</b>에서 한다.
 *
 * <ol>
 *   <li>가져온 사본을 지운다 — 가져온 사본으로 적힌 것과, 끄는 기기가 옛 사본으로 가려 보낸 것. 함께하는 사람이 있어도
 *       지운다(사용자가 확인 창에서 그 수를 보고 골랐다). 하위 작업·체크 기록·회차 예외는 일정과 함께 사라진다
 *   <li>남은 일정의 짝을 푼다 — 우리 원본이다. 짝이 남으면 다시 켤 때 짝이 가리키는 외부 일정을 찾지 못해 내보내지 않는다
 *   <li>그 제공자의 링크를 지운다
 *   <li>끄기 세대를 올린다 — 아직 켜져 있는 다른 기기가 이것을 보고 멈춘다
 * </ol>
 *
 * <p><b>한 몸인 이유는 다른 기기다.</b> 다른 기기는 언제든 대조할 수 있고, 중간 상태(사본은 지웠는데 세대는 그대로)를 보면
 * 사라진 사본을 "사용자가 Omnime에서 지웠다"로 읽고 외부 캘린더의 원본을 지운다. 네이버 가져오기 해제
 * ({@code DisconnectCalendarAccount})는 트랜잭션이 없어도 되지만 — 그쪽은 읽기 전용 사본뿐이고 다른 기기가 없다 — 여기는
 * 아니다.
 *
 * <p>외부 캘린더(애플) 쪽 사본은 서버가 지울 수 없다. 끄는 기기가 이 호출이 성공한 뒤에 지운다 — 서버가 먼저 짝을 풀고 세대를
 * 올려야, 그 뒤 무엇이 사라져도 다른 기기가 원본을 지우지 않는다.
 */
@RequiredArgsConstructor
public class DisconnectCalendarSync {

    /** 요청 하나가 트랜잭션 하나다. 앱이 가려내는 범위(오늘 앞뒤 2년)의 옛 사본 수는 이 수에 닿지 않는다. */
    public static final int MAX_IMPORTED_SCHEDULE_IDS = 5000;

    private final IntegrationProviderRepository providers;
    private final SyncedSchedulePairs schedules;
    private final CalendarSyncLinkRepository links;
    private final CalendarSyncStateRepository states;
    private final Clock clock;

    /**
     * @param importedScheduleIds 끄는 기기가 옛 가져온 사본으로 가려낸 일정 id. 이 사용자의 그 제공자 짝이 아닌 id(남의 일정,
     *     짝 없는 일정, 다른 제공자)는 조용히 건너뛴다 — 기기의 판단이 서버의 사실보다 넓어질 수 없다
     */
    @Transactional
    public CalendarSyncDisconnection disconnect(UUID userId, String providerKey, Collection<UUID> importedScheduleIds) {
        providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey))
                .requireKind(IntegrationProviderKind.CALENDAR);
        if (importedScheduleIds.size() > MAX_IMPORTED_SCHEDULE_IDS) {
            throw new TooManyImportedSchedulesException(importedScheduleIds.size(), MAX_IMPORTED_SCHEDULE_IDS);
        }

        SyncedSchedulePairs.Release release = schedules.release(userId, providerKey, importedScheduleIds);
        links.deleteAllByUserIdAndProviderKey(userId, providerKey);
        CalendarSyncState state = states.advance(userId, providerKey, clock.instant());

        return new CalendarSyncDisconnection(
                release.deleted(),
                release.deletedShared(),
                release.unpaired(),
                state.generation(),
                release.pairedScheduleIds());
    }
}
