package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.home.HomeMetricsRepository;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.registration.EntryConversion;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationCounting;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationOutcomes;
import com.jaeychoi.omnime.domain.admin.registration.RequestSourceOutcome;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * "AI로 등록"과 한눈에의 숫자를 실제 Postgres에서 본다. 방문에 요청을 잇는 창, 다시 보내기를 원래 요청에 합치기, 묶음으로 제안
 * 넓히기, 메신저 가르기가 전부 SQL 안에 있어 틀리면 그럴듯한 숫자가 그대로 화면에 뜬다.
 *
 * <p>한 장면을 세워 두고 여러 각도에서 센다.
 *
 * <ul>
 *   <li>A — AI 탭으로 들어와 5분 뒤 글을 보냄(제안 둘: 눌러서 등록·거절), 2시간 뒤 또 보냄(일정 없음). 메신저 자동 요청도 하나.
 *   <li>B — 위젯으로 들어와 40분 뒤 사진을 보냄(실패) → 다시 보내기가 제안 하나(자동 등록).
 *   <li>C — 위젯으로 들어오기만 함. 손으로 일정 하나를 만듦.
 *   <li>D — 방문 없이 공유하기(대기 제안)와 메모를 함께 보낸 요청(고쳐서 등록).
 *   <li>E — 시험 계정. 들어와서 바로 보냄.
 * </ul>
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class RegistrationQueryTest {

    private static final Instant FROM = Instant.parse("2026-09-10T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-09-11T00:00:00Z");
    private static final Instant T = Instant.parse("2026-09-10T10:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private AdminRows rows;
    private JdbcRegistrationMetricsRepository registrations;
    private final MetricWindow window = new MetricWindow(FROM, TO);
    private final EventFilter everyone = EventFilter.of(null, null, null, true);

    @BeforeEach
    void setUp() {
        rows = new AdminRows(jdbc);
        rows.clear();
        registrations = new JdbcRegistrationMetricsRepository(jdbc);

        Instant before = FROM.minus(Duration.ofDays(30));
        UUID a = rows.user(before);
        UUID b = rows.user(before);
        UUID c = rows.user(before);
        UUID d = rows.user(before);
        UUID e = rows.user(before);
        rows.markTest(e);

        rows.event(a, "conversation_opened", T, "{\"entry\":\"tab\"}");
        UUID group = UUID.randomUUID();
        UUID tapped = rows.proposal(a, "CREATE", "ACCEPTED", "AUTOMATION_MODE", group, T.plusSeconds(360));
        rows.proposal(a, "CREATE", "REJECTED", "AUTOMATION_MODE", group, T.plusSeconds(360));
        rows.job(a, "text", "DONE", T.plusSeconds(300), tapped);
        rows.job(a, "text", "NO_SCHEDULE", T.plus(Duration.ofHours(2)), null);
        UUID messengerProposal = rows.proposal(a, "CREATE", "ACCEPTED", null, null, T);
        rows.job(a, "slack", "DONE", T, messengerProposal);

        rows.event(b, "conversation_opened", T, "{\"entry\":\"widget\"}");
        UUID failed = rows.job(b, "image", "FAILED", T.plus(Duration.ofMinutes(40)), null);
        UUID automatic = rows.proposal(b, "CREATE", "ACCEPTED", null, null, T.plus(Duration.ofMinutes(45)));
        rows.job(b, "image", "DONE", T.plus(Duration.ofMinutes(44)), automatic, failed, null);

        rows.event(c, "conversation_opened", T, "{\"entry\":\"widget\"}");
        rows.schedule(c, "MANUAL", T);

        UUID waiting = rows.proposal(d, "CREATE", "PENDING", "BELOW_CONFIDENCE", null, T);
        rows.job(d, "share", "DONE", T, waiting);
        UUID edited = rows.proposal(d, "CREATE", "PENDING", "AUTOMATION_MODE", null, T.plusSeconds(3600));
        rows.acceptEdited(edited);
        UUID memoJob = rows.job(d, "text", "DONE", T.plusSeconds(3590), edited);
        rows.memoMessage(memoJob, d, T.plusSeconds(3590));

        rows.event(e, "conversation_opened", T, "{\"entry\":\"tab\"}");
        rows.job(e, "text", "NO_SCHEDULE", T.plusSeconds(60), null);
    }

    @Test
    @DisplayName("한 번 쓸 때는 AI 화면을 연 뒤 30분 안의 요청만 그 방문의 요청이다")
    void sessionFunnelLinksRequestsWithinThirtyMinutesOfAVisit() {
        assertThat(registrations.aiFunnel(window, RegistrationCounting.SESSION, Optional.empty(), everyone))
                .containsExactly(
                        new FunnelStep("visited", 3, 3),
                        new FunnelStep("requested", 1, 1),
                        new FunnelStep("found", 1, 1),
                        new FunnelStep("registered", 1, 1),
                        new FunnelStep("returned", 1, 1));
    }

    /** B의 요청은 실패했지만 다시 보내기가 제안을 남겼다 — 원래 요청의 결과로 합친다. 다시 보내기는 "다시 사용"이 아니다. */
    @Test
    @DisplayName("7일 안은 첫 방문 뒤 7일 안의 요청을 잇고, 다시 보내기의 결과를 원래 요청에 합친다")
    void sevenDayFunnelFoldsRetriesIntoTheOriginalRequest() {
        assertThat(registrations.aiFunnel(window, RegistrationCounting.SEVEN_DAYS, Optional.empty(), everyone))
                .containsExactly(
                        new FunnelStep("visited", 3, 3),
                        new FunnelStep("requested", 2, 3),
                        new FunnelStep("found", 2, 2),
                        new FunnelStep("registered", 2, 2),
                        new FunnelStep("returned", 1, 1));
    }

    @Test
    @DisplayName("들어온 곳을 고르면 그 방문만 세고, 시험 계정은 빼지 않으면 들어온다")
    void entryFilterAndTestUsers() {
        assertThat(registrations.aiFunnel(window, RegistrationCounting.SEVEN_DAYS, Optional.of("widget"), everyone))
                .extracting(FunnelStep::name, FunnelStep::users)
                .startsWith(tuple("visited", 2L), tuple("requested", 1L));
        assertThat(registrations
                        .aiFunnel(
                                window,
                                RegistrationCounting.SESSION,
                                Optional.empty(),
                                EventFilter.of(null, null, null, false))
                        .subList(0, 2))
                .containsExactly(new FunnelStep("visited", 4, 4), new FunnelStep("requested", 2, 2));
    }

    @Test
    @DisplayName("들어온 곳별로 방문과 그 방문에 이어 요청한 사람을 센다")
    void entriesCountVisitsAndRequesters() {
        assertThat(registrations.entries(window, RegistrationCounting.SESSION, everyone))
                .containsExactly(EntryConversion.of("widget", 2, 2, 0), EntryConversion.of("tab", 1, 1, 1));
        assertThat(registrations.entries(window, RegistrationCounting.SEVEN_DAYS, everyone))
                .containsExactly(EntryConversion.of("widget", 2, 2, 1), EntryConversion.of("tab", 1, 1, 1));
    }

    @Test
    @DisplayName("보낸 방식은 메신저 → 메모 → 출처 순으로 가르고, 방문과 무관하게 모든 요청을 센다")
    void sourcesSplitRequestsByMethod() {
        assertThat(registrations.sources(window, true))
                .containsExactly(
                        RequestSourceOutcome.of("text", 2, 1, 1, 1, 0, 0, 0, 0, 2, 1),
                        RequestSourceOutcome.of("image", 1, 1, 1, 0, 0, 0, 0, 0, 1, 1),
                        RequestSourceOutcome.of("memo", 1, 1, 1, 0, 0, 0, 0, 0, 1, 1),
                        RequestSourceOutcome.of("messenger", 1, 1, 1, 0, 0, 0, 0, 0, 1, 1),
                        RequestSourceOutcome.of("share", 1, 1, 1, 0, 0, 0, 0, 0, 1, 0));
    }

    @Test
    @DisplayName("등록 결과는 사용자가 보낸 요청의 제안을 눌러서·자동·고쳐서·거절·대기로 가른다")
    void outcomesClassifyProposalsOfUserRequests() {
        assertThat(registrations.outcomes(window, true)).isEqualTo(RegistrationOutcomes.of(1, 1, 1, 1, 1));
    }

    /** 다시 보내기가 거둔 옛 제안과 고쳐져 바뀐 제안은 사람이 거절한 것이 아니다. */
    @Test
    @DisplayName("다시 보내기가 거둔 제안과 고쳐진 제안은 등록 결과에서 빠진다")
    void supersededAndCorrectedProposalsAreNotCounted() {
        UUID user = rows.user(FROM.minus(Duration.ofDays(1)));
        UUID old = rows.proposal(user, "CREATE", "REJECTED", "AUTOMATION_MODE", null, T);
        UUID original = rows.job(user, "text", "DONE", T, old);
        UUID renewed = rows.proposal(user, "CREATE", "PENDING", "AUTOMATION_MODE", null, T.plusSeconds(60));
        rows.job(user, "text", "DONE", T.plusSeconds(50), renewed, original, null);
        UUID corrected = rows.proposal(user, "CREATE", "CORRECTED", "AUTOMATION_MODE", null, T.plusSeconds(120));
        rows.job(user, "text", "DONE", T.plusSeconds(110), corrected);

        assertThat(registrations.outcomes(window, true)).isEqualTo(RegistrationOutcomes.of(1, 1, 1, 1, 2));
    }

    @Test
    @DisplayName("직접 등록의 저장은 손으로 만든 일정이다")
    void manualSchedulesAreTheSavedStep() {
        assertThat(registrations.manualSchedules("saved", window, true)).isEqualTo(new FunnelStep("saved", 1, 1));
    }

    @Test
    @DisplayName("한눈에의 요청은 사용자가 보낸 요청, 등록은 기간 안 제안 가운데 캘린더에 들어간 것(메신저 포함)이다")
    void homeCountsUserRequestsAndRegisteredProposals() {
        JdbcHomeMetricsRepository home = new JdbcHomeMetricsRepository(jdbc);

        assertThat(home.userRequests(window, true)).isEqualTo(new HomeMetricsRepository.Tally(3, 5));
        assertThat(home.proposals(window, true)).isEqualTo(new HomeMetricsRepository.ProposalTally(6, 4));
        assertThat(home.byHour(window, true))
                .extracting(hour -> hour.hour().toString())
                .contains("2026-09-10T10:00:00Z");
    }
}
