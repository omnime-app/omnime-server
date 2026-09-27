package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.format.DateTimeFormatters;
import org.springframework.boot.autoconfigure.web.format.WebConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.convert.ConversionFailedException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.CreateScheduleRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleSummaryResponse;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 시각이 선을 넘을 때의 모양.
 *
 * <p>여기서 쓰는 것은 <b>애플리케이션이 실제로 배선하는</b> 매퍼와 변환기다({@link JacksonAutoConfiguration},
 * {@link WebConversionService}). 테스트가 직접 만든 매퍼로 확인하면 이 파일은 앱이 아니라 자기 설정을
 * 확인하게 된다 — 날짜 필드는 기본값이 서로 달라서 특히 그렇다.
 *
 * <p>선을 넘는 자리가 셋이고, <b>셋의 규칙이 같지 않다.</b>
 *
 * <ol>
 *   <li><b>응답(직렬화)</b> — 오프셋을 붙여 그대로 내보낸다. 숫자(epoch)로 내보내지 않는다.
 *   <li><b>요청 본문(역직렬화)</b> — 오프셋을 UTC로 정규화한다. <b>순간은 그대로다.</b>
 *   <li><b>질의 파라미터</b> — 오프셋을 준 그대로 지킨다. 오프셋이 없으면 거절한다.
 * </ol>
 *
 * <p>2번이 이 저장소에서 가장 오해하기 쉬운 지점이다. 정규화는 <b>순간을 보존</b>하므로 저장도 조회도
 * 옳지만, 그 뒤로 {@code OffsetDateTime}의 <b>벽시계</b>를 만지는 코드(예: {@code with(LocalTime)})는
 * 사용자의 시간대가 아니라 UTC의 벽시계를 만지게 된다. 일정이 어느 시간대의 것인지는 그때부터
 * {@code timezone} 필드만 안다.
 */
class ScheduleTimeWireFormatTest {

    /** 애플리케이션이 배선하는 그 매퍼. 컨텍스트는 닫히지만 매퍼는 그대로 쓸 수 있다. */
    private static final ObjectMapper OBJECT_MAPPER = applicationObjectMapper();

    private static final WebConversionService QUERY_PARAMETERS = new WebConversionService(new DateTimeFormatters());

    private static final OffsetDateTime SEOUL_AFTERNOON = OffsetDateTime.parse("2026-09-05T17:00:00+09:00");

    @Test
    void aResponseCarriesTheOffsetItWasBuiltWith() throws Exception {
        String json = OBJECT_MAPPER.writeValueAsString(ScheduleSummaryResponse.from(schedule(SEOUL_AFTERNOON)));

        assertThat(json).contains("\"startAt\":\"2026-09-05T17:00:00+09:00\"");
    }

    /** 숫자로 내보내면 오프셋이 통째로 사라지고 클라이언트가 시간대를 복원할 근거를 잃는다. */
    @Test
    void aResponseNeverWritesTheTimeAsAnEpochNumber() throws Exception {
        String json = OBJECT_MAPPER.writeValueAsString(ScheduleSummaryResponse.from(schedule(SEOUL_AFTERNOON)));

        assertThat(json).doesNotContain("\"startAt\":1");
    }

    @Test
    void aResponseCarriesTheTimezoneAlongsideTheInstant() throws Exception {
        String json = OBJECT_MAPPER.writeValueAsString(ScheduleResponse.from(schedule(SEOUL_AFTERNOON), null));

        assertThat(json).contains("\"timezone\":\"Asia/Seoul\"");
        assertThat(json).contains("\"startAt\":\"2026-09-05T17:00:00+09:00\"");
    }

    /** 뉴욕 일정이 서울 일정처럼 보이지 않는다. 오프셋이 응답마다 그 일정의 것이다. */
    @Test
    void twoSchedulesInDifferentZonesKeepTheirOwnOffsetsInTheSameResponse() throws Exception {
        OffsetDateTime newYorkAfternoon = OffsetDateTime.parse("2026-09-05T17:00:00-04:00");

        String json = OBJECT_MAPPER.writeValueAsString(List.of(
                ScheduleSummaryResponse.from(schedule(SEOUL_AFTERNOON)),
                ScheduleSummaryResponse.from(schedule(newYorkAfternoon, "America/New_York"))));

        assertThat(json).contains("2026-09-05T17:00:00+09:00").contains("2026-09-05T17:00:00-04:00");
    }

    /** 응답을 다시 읽어도 가리키는 순간이 같다. 왕복에서 잃는 것은 오프셋의 <b>표기</b>뿐이다. */
    @Test
    void aResponseReadBackKeepsTheInstantItCarried() throws Exception {
        String json = OBJECT_MAPPER.writeValueAsString(ScheduleSummaryResponse.from(schedule(SEOUL_AFTERNOON)));

        ScheduleSummaryResponse readBack = OBJECT_MAPPER.readValue(json, ScheduleSummaryResponse.class);

        assertThat(readBack.startAt().toInstant()).isEqualTo(SEOUL_AFTERNOON.toInstant());
    }

    /**
     * <b>요청 본문의 오프셋은 UTC로 정규화된다.</b> 이것을 결함이 아니라 계약으로 적어 두는 이유는
     * {@code start_at} 컬럼이 {@code timestamptz}라 어차피 오프셋을 담지 않기 때문이다 — 저장되는 것은
     * 순간이고, 그 일정을 어느 시간대로 그릴지는 {@code timezone} 컬럼이 든다.
     */
    @Test
    void aRequestBodyOffsetIsNormalisedToUtcButKeepsTheInstant() throws Exception {
        CreateScheduleRequest request = OBJECT_MAPPER.readValue(
                """
                {"title":"팀 회의","startAt":"2026-09-05T17:00:00+09:00",
                 "endAt":"2026-09-05T18:00:00+09:00","allDay":false,"timezone":"Asia/Seoul"}
                """,
                CreateScheduleRequest.class);

        assertThat(request.startAt().getOffset()).as("들어오는 오프셋은 UTC로 눕혀진다").isEqualTo(ZoneOffset.UTC);
        assertThat(request.startAt().toInstant()).as("가리키는 순간은 보존된다").isEqualTo(SEOUL_AFTERNOON.toInstant());
    }

    /**
     * 정규화가 벽시계를 옮긴다는 사실을 눈에 보이게 못박는다. 오후 5시로 보낸 일정의 {@code
     * OffsetDateTime}은 그 뒤로 08:00이라는 벽시계를 들고 다닌다 — 이 값의 <b>벽시계</b>를 만지는 코드는
     * 사용자의 오후가 아니라 UTC의 오전을 만지게 된다.
     */
    @Test
    void theWallClockOfANormalisedRequestIsNoLongerTheUsersWallClock() throws Exception {
        CreateScheduleRequest request = OBJECT_MAPPER.readValue(
                """
                {"title":"팀 회의","startAt":"2026-09-05T17:00:00+09:00",
                 "endAt":"2026-09-05T18:00:00+09:00","allDay":false,"timezone":"Asia/Seoul"}
                """,
                CreateScheduleRequest.class);

        assertThat(request.startAt().toLocalTime()).isEqualTo(java.time.LocalTime.parse("08:00"));
        assertThat(request.startAt()
                        .atZoneSameInstant(java.time.ZoneId.of(request.timezone()))
                        .toLocalTime())
                .as("사용자의 벽시계를 되찾는 길은 timezone 필드를 거치는 것뿐이다")
                .isEqualTo(java.time.LocalTime.parse("17:00"));
    }

    /** 순간이 보존되므로 본문으로 만든 일정과 직접 만든 일정이 같은 일정이다. */
    @Test
    void aScheduleBuiltFromARequestBodyStartsAtTheInstantTheClientMeant() throws Exception {
        CreateScheduleRequest request = OBJECT_MAPPER.readValue(
                """
                {"title":"팀 회의","startAt":"2026-09-05T17:00:00+09:00",
                 "endAt":"2026-09-05T18:00:00+09:00","allDay":false,"timezone":"Asia/Seoul"}
                """,
                CreateScheduleRequest.class);

        Schedule created = Schedule.create(UUID.randomUUID(), request.toNewSchedule(request.description()));

        assertThat(created.startAt().toInstant()).isEqualTo(SEOUL_AFTERNOON.toInstant());
        assertThat(created.timezone()).isEqualTo(java.time.ZoneId.of("Asia/Seoul"));
    }

    /**
     * <b>질의 파라미터는 오프셋을 지킨다.</b> 본문과 규칙이 다르다. 하루의 경계를 정하는 것이 이쪽이라
     * 다행이지만, 두 자리의 규칙이 다르다는 사실 자체를 못박아 둔다.
     */
    @Test
    void aQueryParameterKeepsTheOffsetItWasGiven() {
        OffsetDateTime from =
                (OffsetDateTime) QUERY_PARAMETERS.convert("2026-09-05T00:00:00+09:00", OffsetDateTime.class);

        assertThat(from.getOffset()).isEqualTo(ZoneOffset.ofHours(9));
        assertThat(from.toLocalTime()).isEqualTo(java.time.LocalTime.MIDNIGHT);
    }

    @Test
    void aQueryParameterWithoutAnOffsetIsRejected() {
        assertThatThrownBy(() -> QUERY_PARAMETERS.convert("2026-09-05T00:00:00", OffsetDateTime.class))
                .as("오프셋이 없으면 하루의 경계를 정할 수 없다. 서버가 임의로 정하지 않고 거절한다")
                .isInstanceOf(ConversionFailedException.class);
    }

    @Test
    void aQueryParameterInNewYorkTimeCutsTheDayAtNewYorkMidnight() {
        OffsetDateTime from =
                (OffsetDateTime) QUERY_PARAMETERS.convert("2026-09-05T00:00:00-04:00", OffsetDateTime.class);
        OffsetDateTime to =
                (OffsetDateTime) QUERY_PARAMETERS.convert("2026-09-06T00:00:00-04:00", OffsetDateTime.class);

        assertThat(java.time.Duration.between(from, to)).isEqualTo(java.time.Duration.ofHours(24));
        assertThat(from.toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-05T04:00:00Z").toInstant());
    }

    /** 23시간짜리 날의 경계도 그대로 전달된다. 변환기가 하루를 24시간으로 가정하지 않는다. */
    @Test
    void aQueryParameterCarriesTheBoundariesOfADstShortenedDay() {
        OffsetDateTime from =
                (OffsetDateTime) QUERY_PARAMETERS.convert("2026-03-08T00:00:00-05:00", OffsetDateTime.class);
        OffsetDateTime to =
                (OffsetDateTime) QUERY_PARAMETERS.convert("2026-03-09T00:00:00-04:00", OffsetDateTime.class);

        assertThat(java.time.Duration.between(from, to)).isEqualTo(java.time.Duration.ofHours(23));
    }

    private static Schedule schedule(OffsetDateTime startAt) {
        return schedule(startAt, "Asia/Seoul");
    }

    private static Schedule schedule(OffsetDateTime startAt, String timezone) {
        return Schedule.create(
                UUID.randomUUID(),
                new NewSchedule("팀 회의", null, startAt, startAt.plusHours(1), false, timezone, null, null, List.of()));
    }

    private static ObjectMapper applicationObjectMapper() {
        AtomicReference<ObjectMapper> mapper = new AtomicReference<>();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                .run(context -> mapper.set(context.getBean(ObjectMapper.class)));
        return mapper.get();
    }
}
