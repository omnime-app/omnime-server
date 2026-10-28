package com.jaeychoi.omnime.domain.support.investigate;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.SupportSettings;
import com.jaeychoi.omnime.domain.support.decide.Operator;
import com.jaeychoi.omnime.domain.support.ops.ButtonIds;
import com.jaeychoi.omnime.domain.support.ops.CaseViews;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView;
import com.jaeychoi.omnime.domain.support.ops.OpsChannel;
import com.jaeychoi.omnime.domain.support.ops.OpsInbound;

/** 에러 알림의 [조사] — 운영자만, 같은 에러는 한 시간에 한 번, 결과는 그 알림 아래 스레드에, 근거를 맞춘 것만. */
class InvestigateAlertTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final List<OpsCaseView> threads = new ArrayList<>();
    private final AtomicInteger runs = new AtomicInteger();
    private final InvestigateAlert investigate = new InvestigateAlert(
            ref -> ref.equals("op") ? Optional.of(new Operator(UUID.randomUUID(), "지민", true)) : Optional.empty(),
            alert -> {
                runs.incrementAndGet();
                return Optional.of(new SubmittedInvestigation(
                        List.of("[e1] 같은 요청에서 DB 연결 시간이 지났다", "추측: 트래픽 때문"),
                        List.of(),
                        UserGuidance.NONE,
                        List.of(),
                        List.of(new Evidence("e1", "log", Optional.empty(), "ERROR connection timeout"))));
            },
            new EvidenceCheck(),
            new CaseViews(new SupportSettings(true, 10, true, true)),
            new OpsChannel() {
                @Override
                public Optional<String> post(CaseKind kind, OpsCaseView view) {
                    return Optional.empty();
                }

                @Override
                public void update(String messageRef, OpsCaseView view) {}

                @Override
                public void thread(String messageRef, OpsCaseView view) {
                    threads.add(view);
                }
            },
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void postsOnlySupportedFindingsToTheAlertsThread() {
        String said = investigate.investigate(press("op", "0123456789ab"));

        assertThat(said).contains("스레드");
        assertThat(threads).singleElement().satisfies(view -> {
            assertThat(view.body()).contains("[e1] 같은 요청에서 DB 연결 시간이 지났다").doesNotContain("추측");
            assertThat(view.buttons()).isEmpty();
        });
    }

    @Test
    void onlyOperatorsAndOnceAnHourPerError() {
        assertThat(investigate.investigate(press("stranger", "0123456789ab"))).contains("권한이 없어요");
        investigate.investigate(press("op", "0123456789ab"));
        assertThat(investigate.investigate(press("op", "0123456789ab"))).contains("방금 조사했어요");
        investigate.investigate(press("op", "ba9876543210"));

        assertThat(runs).hasValue(2);
    }

    @Test
    void readsTheSameButtonTextTheAlertWrites() {
        assertThat(ButtonIds.parseAlert("a:0123456789ab:1761641640:a1b2c3d4"))
                .contains(new ButtonIds.AlertButton(
                        "0123456789ab", Instant.ofEpochSecond(1761641640), Optional.of("a1b2c3d4")));
        assertThat(ButtonIds.parseAlert("a:0123456789ab:1761641640:-"))
                .hasValueSatisfying(alert -> assertThat(alert.requestId()).isEmpty());
        assertThat(ButtonIds.parseAlert("a:nothex:1:-")).isEmpty();
        assertThat(ButtonIds.parseAlert("a:0123456789ab:1:../../etc")).isEmpty();
    }

    private static OpsInbound.AlertPressed press(String who, String fingerprint) {
        return new OpsInbound.AlertPressed(
                new ButtonIds.AlertButton(fingerprint, NOW.minusSeconds(60), Optional.of("a1b2c3d4")),
                who,
                "reply",
                "1:2");
    }
}
