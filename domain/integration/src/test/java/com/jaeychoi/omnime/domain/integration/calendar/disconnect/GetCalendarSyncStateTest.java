package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import static com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarProviders.APPLE;
import static com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarProviders.WEBEX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKindMismatchException;

class GetCalendarSyncStateTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryCalendarSyncStates states = new InMemoryCalendarSyncStates();
    private final GetCalendarSyncState get = new GetCalendarSyncState(new CalendarProviders(), states);

    /** 한 번도 끈 적 없으면 세대 0이다. "없음"으로 실패시키면 켜기만 한 기기가 대조마다 넘긴다. */
    @Test
    void answersGenerationZeroWhenSyncWasNeverTurnedOff() {
        CalendarSyncState state = get.get(USER_ID, APPLE);

        assertThat(state.generation()).isZero();
        assertThat(state.disconnectedAt()).isNull();
    }

    @Test
    void answersTheLatestGenerationAndWhenItWasTurnedOff() {
        Instant at = Instant.parse("2026-09-27T00:00:00Z");
        states.advance(USER_ID, APPLE, at.minusSeconds(60));
        states.advance(USER_ID, APPLE, at);

        CalendarSyncState state = get.get(USER_ID, APPLE);

        assertThat(state.generation()).isEqualTo(2);
        assertThat(state.disconnectedAt()).isEqualTo(at);
        assertThat(get.get(UUID.randomUUID(), APPLE).generation())
                .as("another account")
                .isZero();
    }

    @Test
    void rejectsAProviderThatIsNotACalendar() {
        assertThatThrownBy(() -> get.get(USER_ID, WEBEX)).isInstanceOf(IntegrationProviderKindMismatchException.class);
    }
}
