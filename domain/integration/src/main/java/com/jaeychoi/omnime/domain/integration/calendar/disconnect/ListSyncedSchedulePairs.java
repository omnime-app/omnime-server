package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 그 캘린더 제공자와 짝지어진 일정을 훑는다. 앱이 동기화를 끄기 전에 무엇이 어디서 왔는지 세는 데 쓴다 — 가져온 사본은 지울
 * 것이고, 나머지는 짝만 풀 것이다.
 *
 * <p>링크 목록({@code GET /v1/calendar-sync/links})과 다른 것을 본다. 링크는 기기가 올린 대응표라 다른 기기의 대조나 재설치로
 * 빠진 것이 있을 수 있고, 짝은 일정 자신이 든 값이라 빠지지 않는다. 지울 것을 세는 자리라 빠짐이 없는 쪽을 읽는다.
 *
 * <p>커서는 마지막 일정 id다. 앱은 그 값을 해석하지 않고 그대로 돌려보낸다.
 */
@RequiredArgsConstructor
public class ListSyncedSchedulePairs {

    /** 끄기 전에 한 번 훑는 목록이라 크게 잡는다. 몇 장이면 끝나야 확인 창이 늦지 않게 뜬다. */
    public static final int DEFAULT_LIMIT = 500;

    public static final int MAX_LIMIT = 1000;

    private final IntegrationProviderRepository providers;
    private final SyncedSchedulePairs schedules;

    public CursorPage<SyncedSchedulePairs.Pair> list(UUID userId, String providerKey, String cursor, int limit) {
        providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey))
                .requireKind(IntegrationProviderKind.CALENDAR);
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidSyncedSchedulePairPageException("limit must be between 1 and " + MAX_LIMIT + ": " + limit);
        }

        // 하나 더 읽어 다음 장이 있는지 안다. 세는 질의를 따로 두지 않는다.
        List<SyncedSchedulePairs.Pair> fetched = schedules.page(userId, providerKey, after(cursor), limit + 1);
        boolean hasNext = fetched.size() > limit;
        List<SyncedSchedulePairs.Pair> page = hasNext ? fetched.subList(0, limit) : fetched;
        String nextCursor = hasNext ? page.getLast().scheduleId().toString() : null;
        return new CursorPage<>(page, nextCursor, hasNext);
    }

    private static Optional<UUID> after(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(cursor));
        } catch (IllegalArgumentException e) {
            throw new InvalidSyncedSchedulePairPageException("Invalid cursor", e);
        }
    }
}
