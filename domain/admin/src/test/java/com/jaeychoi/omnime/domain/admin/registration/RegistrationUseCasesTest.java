package com.jaeychoi.omnime.domain.admin.registration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter.InvalidEventFilterException;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class RegistrationUseCasesTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-09-10T00:00:00Z"), Instant.parse("2026-09-17T00:00:00Z"));

    private final List<Object> asked = new ArrayList<>();

    @Test
    @DisplayName("세는 방식은 session(기본)과 7d뿐이고 창은 30분과 7일이다")
    void countingIsSessionOrSevenDays() {
        assertThat(RegistrationCounting.parse(null)).isEqualTo(RegistrationCounting.SESSION);
        assertThat(RegistrationCounting.parse(" 7D ")).isEqualTo(RegistrationCounting.SEVEN_DAYS);
        assertThat(RegistrationCounting.SESSION.span().toMinutes()).isEqualTo(30);
        assertThat(RegistrationCounting.SEVEN_DAYS.span().toDays()).isEqualTo(7);
        assertThatThrownBy(() -> RegistrationCounting.parse("month")).isInstanceOf(InvalidEventFilterException.class);
    }

    @Test
    @DisplayName("AI로 등록은 고른 들어온 곳과 세는 방식을 그대로 넘기고 응답에 적는다")
    void aiRegistrationsPassTheChosenEntryAndCounting() {
        AiRegistrations registrations = new GetAiRegistrations(recordingRepository())
                .of(WINDOW, RegistrationCounting.SEVEN_DAYS, " widget ", EventFilter.of(null, null, null, true));

        assertThat(registrations.counting()).isEqualTo("7d");
        assertThat(registrations.countingMinutes()).isEqualTo(7 * 24 * 60);
        assertThat(registrations.entry()).contains("widget");
        assertThat(registrations.returnDays()).isEqualTo(7);
        assertThat(asked).containsExactly(Optional.of("widget"), true, true);
    }

    @Test
    @DisplayName("단계의 비율은 앞 단계 사람 수 대비이고, 첫 단계와 앞 단계가 0명인 단계는 비어 있다")
    void stepRatesAreRelativeToThePreviousStep() {
        assertThat(FunnelStep.withRates(List.of(
                                new FunnelStep("visited", 4, 9),
                                new FunnelStep("requested", 2, 3),
                                new FunnelStep("found", 0, 0),
                                new FunnelStep("registered", 0, 0)))
                        .stream()
                        .map(FunnelStep::rate))
                .containsExactly(Optional.empty(), Optional.of(0.5), Optional.of(0d), Optional.empty());
    }

    @Test
    @DisplayName("들어온 곳은 소문자 이름만 받는다")
    void rejectsAMalformedEntry() {
        assertThatThrownBy(() -> new GetAiRegistrations(recordingRepository())
                        .of(WINDOW, RegistrationCounting.SESSION, "Tab; DROP", EventFilter.none()))
                .isInstanceOf(InvalidEventFilterException.class);
    }

    @Test
    @DisplayName("비율은 분모가 0이면 0이다")
    void ratesAreZeroWithoutADenominator() {
        assertThat(EntryConversion.of("tab", 0, 0, 0).requestRate()).isZero();
        assertThat(EntryConversion.of("tab", 4, 4, 1).requestRate()).isEqualTo(0.25);
        RequestSourceOutcome outcome = RequestSourceOutcome.of("text", 4, 2, 2, 1, 1, 0, 0, 0, 4, 3);
        assertThat(outcome.foundRate()).isEqualTo(0.5);
        assertThat(outcome.failedRate()).isEqualTo(0.25);
        assertThat(outcome.registrationRate()).isEqualTo(0.75);
        assertThat(RequestSourceOutcome.of("share", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
                        .registrationRate())
                .isZero();
        assertThat(RegistrationOutcomes.of(3, 2, 1, 4, 5).registered()).isEqualTo(6);
        assertThat(RegistrationOutcomes.of(3, 2, 1, 4, 5).total()).isEqualTo(15);
    }

    @Test
    @DisplayName("직접 등록은 연 것(이벤트)과 저장(서버 기록)을 두 단계로, 들어온 곳은 열기·저장 이벤트를 합친다")
    void manualRegistrationsMergeOpensAndSavesByEntry() {
        FunnelRepository events = new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                return List.of(new FunnelStep("event_form_opened", 5, 9));
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                assertThat(propKey).isEqualTo("entry");
                return name.equals("event_form_opened")
                        ? List.of(new FunnelValueCount("add_button", 4, 6), new FunnelValueCount("calendar_day", 2, 3))
                        : List.of(new FunnelValueCount("add_button", 3, 3), new FunnelValueCount("widget", 1, 1));
            }
        };

        ManualRegistrations manual =
                new GetManualRegistrations(events, recordingRepository()).of(WINDOW, EventFilter.none());

        assertThat(manual.steps())
                .containsExactly(
                        new FunnelStep("opened", 5, 9, List.of(), Optional.empty()),
                        new FunnelStep("saved", 2, 4, List.of(), Optional.of(0.4)));
        assertThat(manual.entries())
                .containsExactly(
                        ManualEntry.of("add_button", 6, 4, 3, 3),
                        ManualEntry.of("calendar_day", 3, 2, 0, 0),
                        ManualEntry.of("widget", 0, 0, 1, 1));
        assertThat(manual.entries().getFirst().saveRate()).isEqualTo(0.5);
    }

    private RegistrationMetricsRepository recordingRepository() {
        return new RegistrationMetricsRepository() {
            @Override
            public List<FunnelStep> aiFunnel(
                    MetricWindow window, RegistrationCounting counting, Optional<String> entry, EventFilter filter) {
                asked.add(entry);
                return List.of();
            }

            @Override
            public List<EntryConversion> entries(
                    MetricWindow window, RegistrationCounting counting, EventFilter filter) {
                return List.of();
            }

            @Override
            public List<RequestSourceOutcome> sources(MetricWindow window, boolean excludeTestUsers) {
                asked.add(excludeTestUsers);
                return List.of();
            }

            @Override
            public RegistrationOutcomes outcomes(MetricWindow window, boolean excludeTestUsers) {
                asked.add(excludeTestUsers);
                return RegistrationOutcomes.none();
            }

            @Override
            public FunnelStep manualSchedules(String stepName, MetricWindow window, boolean excludeTestUsers) {
                return new FunnelStep(stepName, 2, 4);
            }
        };
    }
}
