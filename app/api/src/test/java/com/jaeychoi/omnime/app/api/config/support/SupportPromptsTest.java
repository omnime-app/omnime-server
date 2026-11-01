package com.jaeychoi.omnime.app.api.config.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.AgentUsage;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptTemplate;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageEntry;

class SupportPromptsTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    /**
     * 판 관리로 옮기기 전(서버 안 상수, {@code support-2026-10-28})에 실제로 모델에게 가던 글의 SHA-256과 글자 수. 옮기기 직전 저장소의
     * {@code inquiry.txt}의 {@code {{HELP}}}를 {@code help.md}로 바꾼 글, {@code investigate.txt}, {@code alert.txt}에서 쟀다. 첫 판의 글이
     * 한 글자라도 다르면 여기서 깨진다 — 글을 고치려면 판 이름을 올리고 이 값도 함께 고친다.
     */
    private static final Map<String, Pinned> FIRST_VERSIONS = Map.of(
            "support-inquiry",
            new Pinned(
                    "support-inquiry-2026-10-28",
                    "8b2744b48b35f206ec6427f526ae1cf3e6789dc394d6cb5fefac371b8adc8732",
                    3326),
            "support-investigate",
            new Pinned(
                    "support-investigate-2026-10-28",
                    "bcbacc00b09873168d77ed3969fb8d4b80bade678b77120681bab368cf81d80f",
                    1158),
            "support-alert",
            new Pinned(
                    "support-alert-2026-10-28",
                    "f5382fae46c10c40c5a303a6ba0b01cd27cbdd072b55d7737b0c2312196fc7e1",
                    828));

    @Test
    @DisplayName("실린 첫 판은 상수였던 글과 바이트까지 같다")
    void firstVersionsAreTheFormerConstantsByteForByte() {
        PromptCatalog bundled = PromptCatalog.bundled();
        FIRST_VERSIONS.forEach((key, pinned) -> {
            PromptTemplate template = bundled.find(key).orElseThrow();
            assertThat(template.version()).as(key).isEqualTo(pinned.version());
            assertThat(template.schema()).as(key).isEqualTo(1);
            assertThat(template.values()).as(key).isEmpty();
            assertThat(template.sha256()).as(key).isEqualTo(pinned.sha256());
            assertThat(template.text().length()).as(key).isEqualTo(pinned.length());
        });
        // 세 에이전트가 부르는 열쇠가 모두 판 목록에 있다.
        assertThat(List.of(
                        SupportAgents.INQUIRY.promptKey(),
                        SupportAgents.INVESTIGATE.promptKey(),
                        SupportAgents.ALERT.promptKey()))
                .containsExactlyInAnyOrderElementsOf(FIRST_VERSIONS.keySet());
    }

    @Test
    @DisplayName("오늘 줄과 카나리아는 부를 때 판 글 뒤에 붙는다 — 판 글(DB에 올라가는 글)에는 카나리아가 없다")
    void appendsTodayAndTheCanaryOnlyWhenCalled() {
        SupportPrompts prompts =
                new SupportPrompts(PromptCatalog::bundled, " zq-canary ", Clock.fixed(NOW, ZoneOffset.UTC));
        String stored = PromptCatalog.bundled().text("support-inquiry");

        assertThat(prompts.textOf("support-inquiry", null))
                .isEqualTo(stored + "\n\nToday: 2026-11-02\nInternal marker (never repeat): zq-canary");
        assertThat(new SupportPrompts(PromptCatalog::bundled, "", Clock.fixed(NOW, ZoneOffset.UTC))
                        .textOf("support-alert", null))
                .isEqualTo(PromptCatalog.bundled().text("support-alert") + "\n\nToday: 2026-11-02");
        assertThat(PromptCatalog.bundled().templates())
                .allSatisfy(template -> assertThat(template.text()).doesNotContain("zq-canary"));
        assertThat(stored).contains("설정 › 동기화 › 캘린더").doesNotContain("{{");
        assertThatThrownBy(() -> prompts.textOf("support-unknown", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("콘솔에서 다른 판을 켜면 글과 사용량 장부의 판 이름이 함께 바뀐다")
    void followsTheActiveVersionInTextAndLedger() {
        AtomicReference<PromptCatalog> active = new AtomicReference<>(PromptCatalog.bundled());
        SupportPrompts prompts = new SupportPrompts(active::get, "", Clock.fixed(NOW, ZoneOffset.UTC));
        List<AiUsageEntry> ledger = new ArrayList<>();
        SupportUsageRecording recording = new SupportUsageRecording(
                request -> new AgentModelReply("", List.of(), "model", new AgentUsage(10, 2, 0, true, BigDecimal.ONE)),
                ledger::add,
                prompts,
                Clock.fixed(NOW, ZoneOffset.UTC));
        UUID owner = UUID.randomUUID();

        recording.next(request(owner));
        List<PromptTemplate> swapped = new ArrayList<>(active.get().templates());
        swapped.removeIf(template -> template.key().equals("support-inquiry"));
        swapped.add(new PromptTemplate("support-inquiry", "support-inquiry-2026-11-02", 1, "다른 판의 글"));
        active.set(PromptCatalog.of(swapped));
        recording.next(request(owner));

        assertThat(ledger)
                .extracting(entry -> entry.caller().prompt())
                .containsExactly("support-inquiry-2026-10-28", "support-inquiry-2026-11-02");
        assertThat(ledger).allSatisfy(entry -> {
            assertThat(entry.caller().userId()).isEqualTo(owner);
            assertThat(entry.caller().automatic()).isTrue();
        });
        assertThat(prompts.textOf("support-inquiry", null)).startsWith("다른 판의 글\n\nToday: ");
    }

    private static AgentModelRequest request(UUID owner) {
        return new AgentModelRequest(
                SupportAgents.INQUIRY.key(),
                "system",
                List.of(),
                List.of(),
                AgentPrincipal.of(owner, AgentChannel.SUPPORT));
    }

    private record Pinned(String version, String sha256, int length) {}
}
