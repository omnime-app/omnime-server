package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import static com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarProviders.APPLE;
import static com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarProviders.WEBEX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKindMismatchException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.support.common.CursorPage;

/** 끄기 전에 짝을 훑는 목록 — 장 넘기기, 다른 계정·다른 제공자와의 격리, 페이지 요청의 범위. */
class ListSyncedSchedulePairsTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemorySyncedSchedulePairs schedules = new InMemorySyncedSchedulePairs();
    private final ListSyncedSchedulePairs list = new ListSyncedSchedulePairs(new CalendarProviders(), schedules);

    /** 커서를 그대로 돌려보내며 넘기면 빠짐도 겹침도 없이 끝까지 간다. 마지막 장의 커서는 비어 있다. */
    @Test
    void walksEveryPairOnceByPassingTheCursorBack() {
        List<UUID> ids = IntStream.range(0, 5)
                .mapToObj(i -> schedules.add(USER_ID, APPLE, "EK-" + i, i % 2 == 0, false))
                .sorted()
                .toList();

        List<UUID> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            CursorPage<SyncedSchedulePairs.Pair> page = list.list(USER_ID, APPLE, cursor, 2);
            page.content().forEach(pair -> seen.add(pair.scheduleId()));
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null);

        assertThat(seen).containsExactlyElementsOf(ids);
        assertThat(pages).isEqualTo(3);
    }

    @Test
    void endsWithoutACursorWhenEverythingFitsOnOnePage() {
        schedules.add(USER_ID, APPLE, "EK-1", true, true);

        CursorPage<SyncedSchedulePairs.Pair> page =
                list.list(USER_ID, APPLE, null, ListSyncedSchedulePairs.DEFAULT_LIMIT);

        assertThat(page.nextCursor()).isNull();
        assertThat(page.content()).singleElement().satisfies(pair -> {
            assertThat(pair.externalEventId()).isEqualTo("EK-1");
            assertThat(pair.imported()).isTrue();
            assertThat(pair.shared()).isTrue();
        });
    }

    /** 남의 짝과 다른 제공자의 짝은 세지 않는다. 섞이면 끄는 기기가 지울 수를 부풀려 말한다. */
    @Test
    void listsOnlyThisAccountsPairsWithThisProvider() {
        UUID mine = schedules.add(USER_ID, APPLE, "EK-1", false, false);
        schedules.add(UUID.randomUUID(), APPLE, "EK-2", false, false);
        schedules.add(USER_ID, "google_calendar", "G-1", false, false);

        assertThat(list.list(USER_ID, APPLE, null, 10).content())
                .extracting(SyncedSchedulePairs.Pair::scheduleId)
                .containsExactly(mine);
    }

    @Test
    void rejectsALimitOutsideTheRange() {
        assertThatThrownBy(() -> list.list(USER_ID, APPLE, null, 0))
                .isInstanceOf(InvalidSyncedSchedulePairPageException.class);
        assertThatThrownBy(() -> list.list(USER_ID, APPLE, null, ListSyncedSchedulePairs.MAX_LIMIT + 1))
                .isInstanceOf(InvalidSyncedSchedulePairPageException.class);
    }

    @Test
    void rejectsACursorItDidNotHandOut() {
        assertThatThrownBy(() -> list.list(USER_ID, APPLE, "not-a-cursor", 10))
                .isInstanceOf(InvalidSyncedSchedulePairPageException.class);
    }

    @Test
    void rejectsAProviderThatIsNotACalendarAndOneItDoesNotKnow() {
        assertThatThrownBy(() -> list.list(USER_ID, WEBEX, null, 10))
                .isInstanceOf(IntegrationProviderKindMismatchException.class);
        assertThatThrownBy(() -> list.list(USER_ID, "google_calendar", null, 10))
                .isInstanceOf(IntegrationProviderNotFoundException.class);
    }
}
