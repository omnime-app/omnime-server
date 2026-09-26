package com.jaeychoi.omnime.domain.integration.calendar;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 한 번 대조하고 나서 바뀐 링크들을 한꺼번에 올린다. 링크 하나에 요청 하나를 쓰면 3개월 창을
 * 맞추는 데 왕복이 그 수만큼 들고, 중간에 끊기면 서버가 절반만 아는 상태로 남는다.
 *
 * <p>부분 갱신이지 전체 교체가 아니다. 대조는 창(지금은 3개월) 안에서만 일어나므로, 받은 목록에
 * 없는 링크는 "지워진 것"이 아니라 "이번 창 밖의 것"이다. 전체 교체로 두면 창 밖의 링크가 동기화
 * 한 번에 통째로 사라지고 그 일정들이 다음에 다시 미러링된다. 지우는 것은
 * {@link DeleteCalendarSyncLinks}가 따로 받는다.
 *
 * <p>응답은 그 제공자의 <b>전체</b> 링크다. 앱은 방금 올린 것의 id가 필요하고(나중에 지울 대상을
 * 가리켜야 한다), 창 밖의 것까지 함께 받아도 손해가 없다. 나눠 두면 앱이 저장 직후 다시 조회하고
 * 그 사이에 어긋난다.
 */
@RequiredArgsConstructor
public class UpsertCalendarSyncLinks {

    /**
     * 요청 하나가 트랜잭션 하나다. 3개월 창의 실제 건수는 이 수에 닿지 않으므로, 닿았다면 창을 잘못
     * 잡았거나 대조가 아니라 전체를 올리고 있다는 신호다.
     */
    public static final int MAX_LINKS = 500;

    private final IntegrationProviderRepository providers;
    private final CalendarSyncLinkRepository links;
    private final SyncedScheduleChecker schedules;
    private final Clock clock;

    public List<CalendarSyncLink> upsert(UUID userId, String providerKey, List<CalendarSyncLinkDraft> drafts) {
        providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey))
                .requireKind(IntegrationProviderKind.CALENDAR);
        if (drafts.size() > MAX_LINKS) {
            throw new TooManyCalendarSyncLinksException(drafts.size(), MAX_LINKS);
        }
        // 하나라도 볼 수 없는 일정을 가리키면 요청 전체를 거절한다. 부분 저장은 앱이 다음 대조에서 무엇을
        // 다시 올려야 하는지 알 수 없게 만든다.
        schedules.requireReadable(
                userId, drafts.stream().map(CalendarSyncLinkDraft::scheduleId).toList());

        Instant syncedAt = clock.instant();
        links.upsertAll(drafts.stream()
                .map(draft -> CalendarSyncLink.of(userId, providerKey, draft, syncedAt))
                .toList());

        return links.findAllByUserIdAndProviderKey(userId, providerKey);
    }
}
