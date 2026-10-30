package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleCursorPageResponse;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 두 엔드포인트가 같은 응답 타입을 쓰므로, 어느 쪽이 {@code totalElements}를 채우는지는 타입이 아니라
 * 이 매핑이 정한다. 클라이언트가 디코더 하나로 양쪽을 읽으니 나가는 모양을 고정해 둔다.
 */
class ScheduleCursorPageResponseTest {

    // 앱이 실제로 쓰는 매퍼와 같은 모듈 구성이어야 날짜 필드에서 막히지 않는다.
    private final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json().build();

    @Test
    void aSearchFirstPageCarriesTheTotalOnTheWire() throws Exception {
        ScheduleCursorPageResponse response =
                ScheduleCursorPageResponse.from(new CursorPage<>(List.of(schedule()), "next", true, Optional.of(37L)));

        assertThat(response.totalElements()).isEqualTo(37L);
        assertThat(objectMapper.writeValueAsString(response)).contains("\"totalElements\":37");
    }

    /** 목록 조회와 검색의 두 번째 이후 페이지. 필드는 남되 값이 없다. */
    @Test
    void aPageWithoutATotalSerialisesItAsNull() throws Exception {
        ScheduleCursorPageResponse response =
                ScheduleCursorPageResponse.from(new CursorPage<>(List.of(schedule()), null, false));

        assertThat(response.totalElements()).isNull();
        assertThat(objectMapper.writeValueAsString(response)).contains("\"totalElements\":null");
    }

    private static Schedule schedule() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-01T09:00:00Z");
        return new Schedule(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "팀 회의",
                null,
                startAt,
                startAt.plusHours(1),
                false,
                ZoneId.of("UTC"),
                null,
                null,
                null,
                ScheduleSource.MANUAL,
                false,
                null,
                ScheduleOrigin.none(),
                ExternalCalendarLink.none(),
                ScheduleStatus.ACTIVE,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                List.of(),
                null,
                List.of());
    }
}
