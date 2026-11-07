package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;

/**
 * 제안의 원문은 사람이 보낸 글 그대로다(2026-11-07) — 모델에게 준 포장(영어 안내·시각·말한 사람·따옴표·메모 줄·사진 수)이 원문으로 남아 요청 기록과
 * 모임 카드 인용에 "Messages from a messenger room… NEW: [2026-11-06 10:00 Fri] A: \"…\\n…\""이 그대로 보였다.
 */
class ProposalOriginalTextTest {
    private static final Instant AT = Instant.parse("2026-11-06T01:00:00Z");

    @Test
    void roomPostsAreJoinedAsWrittenWithoutWrapperSpeakerOrQuotes() {
        String poster = "📣 홈커밍 데이 신청 안내\n🔷 행사 일시 : 2026년 11월 18일(수), 19:00 ~ 22:00";
        List<InterpretationMessage> posts = List.of(
                InterpretationMessage.posted(poster, AT, new RoomPost(UUID.randomUUID(), "A")),
                InterpretationMessage.posted("  저 갈게요 ", AT.plusSeconds(60), new RoomPost(UUID.randomUUID(), "B")));

        String original = AgentInterpretationTurns.originalOf(posts);

        assertThat(original).isEqualTo(poster + "\n저 갈게요");
        assertThat(original).doesNotContain("Messages from", "NEW:", "[2026-", "A:", "\\n");
    }

    @Test
    void typedTextLeavesOutMemoLinesAndPhotoCount() {
        InterpretationMessage said = new InterpretationMessage(
                UUID.randomUUID(),
                "이거 일정 넣어 줘",
                List.of("photos/a.jpg"),
                List.of(new WrittenNote("금요일 7시 저녁", AT)),
                AT,
                null);

        assertThat(AgentInterpretationTurns.originalOf(List.of(said))).isEqualTo("이거 일정 넣어 줘");
    }

    @Test
    void memoTextStandsInWhenNothingWasTyped() {
        InterpretationMessage memoOnly = new InterpretationMessage(
                UUID.randomUUID(), null, List.of(), List.of(new WrittenNote("금요일 7시 저녁", AT)), AT, null);

        assertThat(AgentInterpretationTurns.originalOf(List.of(memoOnly))).isEqualTo("금요일 7시 저녁");
    }

    @Test
    void aPhotoOnlyRequestHasNoOriginalText() {
        InterpretationMessage photoOnly =
                new InterpretationMessage(UUID.randomUUID(), null, List.of("photos/a.jpg"), List.of(), AT, null);

        assertThat(AgentInterpretationTurns.originalOf(List.of(photoOnly))).isEmpty();
    }

    /** 맡긴 에이전트(일정·모임)가 제안을 만들어도 원문은 같은 것이다 — 맡기며 받은 일 글이 아니다. */
    @Test
    void theOriginalTravelsWithTheTurnIntoADelegatedAgent() {
        ToolContext turn = ToolContext.root(
                        AgentPrincipal.of(UUID.randomUUID(), AgentChannel.APP), UUID.randomUUID(), "guide")
                .forTurn("치과 4시로[ref s1]\n(photos attached: 1)", "치과 4시로", Optional.of("text"), Optional.empty())
                .withImages(List.of())
                .delegatedTo("schedule");

        assertThat(turn.original()).isEqualTo("치과 4시로");
        assertThat(turn.turnText()).contains("(photos attached: 1)");
    }
}
