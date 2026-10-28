package com.jaeychoi.omnime.infrastructure.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.ops.OpsCaseView;

/** 상한을 넘으면 Discord가 메시지를 통째로 거절하므로 자르고, 아무도 부르지 않는다. */
class DiscordMessagesTest {

    @Test
    @SuppressWarnings("unchecked")
    void staysWithinTheLimitsAndMentionsNobody() {
        List<OpsCaseView.Button> buttons = IntStream.range(0, 7)
                .mapToObj(i -> new OpsCaseView.Button("b:" + i, "버튼" + i, OpsCaseView.Style.SECONDARY))
                .toList();
        OpsCaseView view = new OpsCaseView(
                "@everyone " + "가".repeat(400),
                OpsCaseView.Tone.WAITING,
                "나".repeat(5000),
                List.of(new OpsCaseView.Field("사용자", "u-7f3a2c")),
                List.of(new OpsCaseView.Draft("사용자에게 보낼 말 · [확인]", "다".repeat(2000))),
                buttons,
                Optional.empty());

        Map<String, Object> message = DiscordMessages.of(view);
        Map<String, Object> embed = ((List<Map<String, Object>>) message.get("embeds")).getFirst();

        assertThat((String) embed.get("title")).hasSizeLessThanOrEqualTo(256);
        assertThat((String) embed.get("description")).hasSizeLessThanOrEqualTo(4096);
        assertThat(((List<Map<String, Object>>) embed.get("fields")))
                .allSatisfy(field -> assertThat((String) field.get("value")).hasSizeLessThanOrEqualTo(1024));
        assertThat((List<?>) message.get("components")).hasSize(2);
        assertThat(message.get("allowed_mentions")).isEqualTo(Map.of("parse", List.of()));
    }
}
